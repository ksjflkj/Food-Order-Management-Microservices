package com.foodorder.file.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.file.client.OrderEvidenceClient;
import com.foodorder.file.client.dto.*;
import com.foodorder.file.config.*;
import com.foodorder.file.service.UploadQuotaLimiter;
import com.foodorder.file.vo.EvidenceFileVO;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

/** 私有文件始终在静态目录外；每次读取先取得订单服务的当前权限。 */
@Service
public class PrivateEvidenceStorageService {
    private static final int MAX_BYTES=5*1024*1024;
    private final Path root;
    private final OrderEvidenceClient orders;
    private final UploadQuotaLimiter quota;
    // 解码后的像素占用远大于压缩字节，限制本实例并行上传以保护共享HTTP线程及堆。
    private final java.util.concurrent.Semaphore uploads=new java.util.concurrent.Semaphore(4);
    public PrivateEvidenceStorageService(PrivateEvidenceProperties properties,FileStorageProperties publicProperties,
            OrderEvidenceClient orders,UploadQuotaLimiter quota) {
        this.orders=orders; this.quota=quota;
        root=properties.isEnabled() ? privateRoot(properties.getPath(),publicProperties.getPath()) : null;
    }
    public EvidenceFileVO upload(Long userId,String role,Long orderId,String requestNo,MultipartFile file) {
        requireUserId(userId); require("USER".equals(role),403,"仅用户可上传售后凭证"); requireInstalled();
        require(uploads.tryAcquire(),429,"凭证上传繁忙，请稍后使用原请求重试");
        try { return uploadOwned(userId,orderId,requestNo,file); }
        finally { uploads.release(); }
    }
    private EvidenceFileVO uploadOwned(Long userId,Long orderId,String requestNo,MultipartFile file) {
        require(orderId!=null && orderId>0 && requestNo!=null && requestNo.matches("[A-Za-z0-9_-]{1,64}"),400,"订单或上传请求号无效");
        Image image=validate(file);
        EvidencePermitDTO permit=checked(orders.reserve(userId,new EvidenceUploadCommand(orderId,requestNo,image.type(),(long)image.bytes().length,image.hash())));
        require(Objects.equals(permit.contentSha256(),image.hash()) && Objects.equals(permit.contentType(),image.type())
                && Objects.equals(permit.byteSize(),(long)image.bytes().length),409,"凭证原上传事实不一致");
        Path target=target(permit);
        require(Set.of("RESERVED","READY").contains(permit.status()),409,"凭证已经撤销");
        // 已就绪的同请求重放也检查共享存储，不能掩盖文件丢失。
        if ("READY".equals(permit.status())) { verifyStored(target,permit); return EvidenceVoMapper.INSTANCE.file(permit); }
        quota.reserveEvidence(userId,permit.storageKey(),image.bytes().length);
        store(target,image.bytes(),permit);
        EvidencePermitDTO completed=checked(orders.ready(userId,permit.fileId()));
        if (completed.equals(new EvidencePermitDTO(permit.fileId(),permit.storageKey(),"RETIRED",permit.contentType(),permit.byteSize(),permit.contentSha256()))) {
            deleteRetired(target,userId,permit.storageKey()); throw new BusinessException(409,"凭证已经撤销");
        }
        require(completed.equals(new EvidencePermitDTO(permit.fileId(),permit.storageKey(),"READY",permit.contentType(),permit.byteSize(),permit.contentSha256())),409,"凭证写入确认不一致");
        return EvidenceVoMapper.INSTANCE.file(completed);
    }
    public ReadFile read(Long actorId,String role,Long fileId) {
        requireUserId(actorId); requireInstalled();
        require(role!=null && Set.of("USER","MERCHANT","ADMIN").contains(role) && fileId!=null && fileId>0,403,"无权访问凭证");
        var permit=checked(orders.permit(actorId,role,fileId));
        require(Objects.equals(fileId,permit.fileId()) && "READY".equals(permit.status()),403,"凭证尚未就绪");
        return new ReadFile(verifyStored(target(permit),permit),permit.contentType());
    }
    public void retire(Long userId,String role,Long fileId) {
        requireUserId(userId); require("USER".equals(role),403,"仅上传者可删除未提交凭证"); requireInstalled();
        require(fileId!=null && fileId>0,400,"凭证编号无效");
        var permit=checked(orders.retire(userId,fileId));
        require(Objects.equals(fileId,permit.fileId()) && "RETIRED".equals(permit.status()),409,"凭证撤销未确认");
        deleteRetired(target(permit),userId,permit.storageKey());
    }
    private void deleteRetired(Path path,Long userId,String storageKey) {
        try { Files.deleteIfExists(path); }
        catch (IOException ex) { throw unavailable("凭证删除暂未完成，请使用原编号重试"); }
        quota.retireEvidence(userId,storageKey);
    }
    private Image validate(MultipartFile file) {
        require(file!=null && !file.isEmpty() && file.getSize()<=MAX_BYTES,400,"凭证不能为空或超过5MB");
        require(file.getContentType()!=null && Set.of("image/png","image/jpeg").contains(file.getContentType()),400,"凭证仅支持PNG或JPEG图片");
        try (InputStream input=file.getInputStream()) {
            byte[] bytes=input.readNBytes(MAX_BYTES+1);
            require(bytes.length>0 && bytes.length<=MAX_BYTES && bytes.length==file.getSize(),400,"凭证实际大小无效");
            try (var stream=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers=ImageIO.getImageReaders(stream); require(readers.hasNext(),400,"凭证图片内容无效");
                var reader=readers.next();
                try {
                    String format=reader.getFormatName();
                    String mime="PNG".equalsIgnoreCase(format) ? "image/png" : "JPEG".equalsIgnoreCase(format) ? "image/jpeg" : null;
                    require(Objects.equals(mime,file.getContentType()),400,"凭证图片类型不符");
                    reader.setInput(stream,true,true); int width=reader.getWidth(0),height=reader.getHeight(0);
                    require(width>0 && height>0 && width<=8192 && height<=8192 && (long)width*height<=12_000_000,400,"凭证图片尺寸过大");
                    require(reader.read(0)!=null,400,"凭证图片内容损坏");
                    return new Image(bytes,mime,hash(bytes));
                } finally { reader.dispose(); }
            }
        } catch (IOException ex) { throw new BusinessException(400,"凭证图片无法读取或已损坏"); }
    }
    private void store(Path target,byte[] bytes,EvidencePermitDTO permit) {
        Path temporary=null;
        try {
            if (Files.exists(target,LinkOption.NOFOLLOW_LINKS)) { verifyStored(target,permit); return; }
            temporary=Files.createTempFile(root,"evidence-",".tmp");
            try (FileChannel channel=FileChannel.open(temporary,StandardOpenOption.WRITE)) {
                ByteBuffer buffer=ByteBuffer.wrap(bytes); while (buffer.hasRemaining()) channel.write(buffer); channel.force(true);
            }
            // 所有并发请求都已绑定同一摘要；原子发布前后仍检查文件，避免半文件被读取。
            Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE); temporary=null;
            verifyStored(target,permit);
        } catch (IOException ex) { throw unavailable("凭证写入暂未确认，请使用原请求号重试"); }
        finally { if (temporary!=null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { } }
    }
    private byte[] verifyStored(Path path,EvidencePermitDTO permit) {
        try {
            require(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(path),503,"凭证文件暂不可读取");
            try (InputStream input=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes=input.readNBytes(MAX_BYTES+1);
                require(bytes.length<=MAX_BYTES && Objects.equals((long)bytes.length,permit.byteSize())
                        && hash(bytes).equals(permit.contentSha256()),503,"凭证内容校验未通过"); return bytes;
            }
        } catch (IOException ex) { throw unavailable("凭证文件暂不可读取"); }
    }
    private Path target(EvidencePermitDTO permit) {
        require(permit.fileId()!=null && permit.fileId()>0 && permit.storageKey()!=null && permit.storageKey().matches("[a-f0-9]{32}\\.bin")
                && permit.contentType()!=null && Set.of("image/png","image/jpeg").contains(permit.contentType())
                && permit.byteSize()!=null && permit.byteSize()>0 && permit.byteSize()<=MAX_BYTES
                && permit.contentSha256()!=null && permit.contentSha256().matches("[a-f0-9]{64}"),503,"凭证权限事实不完整");
        Path target=root.resolve(permit.storageKey()).normalize(); require(target.getParent().equals(root),503,"凭证存储配置无效");
        return target;
    }
    private static Path privateRoot(String privatePath,String publicPath) {
        try {
            Path privateRoot=Path.of(privatePath).toAbsolutePath().normalize();
            Path publicRoot=Path.of(publicPath==null || publicPath.isBlank() ? "./uploads" : publicPath).toAbsolutePath().normalize();
            if (privateRoot.startsWith(publicRoot) || publicRoot.startsWith(privateRoot)) throw new IllegalStateException("私有凭证目录必须与公开静态目录分离");
            Files.createDirectories(privateRoot); Files.createDirectories(publicRoot);
            Path realPrivate=privateRoot.toRealPath(),realPublic=publicRoot.toRealPath();
            if (realPrivate.startsWith(realPublic) || realPublic.startsWith(realPrivate) || Files.isSymbolicLink(privateRoot))
                throw new IllegalStateException("私有凭证目录不得通过链接暴露为公开目录");
            return realPrivate;
        } catch (IOException | InvalidPathException ex) { throw new IllegalStateException("私有凭证目录初始化失败"); }
    }
    private EvidencePermitDTO checked(Result<EvidencePermitDTO> result) {
        if (result==null || result.getCode()!=200 || result.getData()==null) throw BusinessException.fromResult(result,"凭证权限未确认");
        return result.getData();
    }
    private void requireInstalled() { require(root!=null,503,"私有凭证存储能力未启用"); }
    private static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static void require(boolean condition,int code,String message) { if (!condition) throw new BusinessException(code,message); }
    private static BusinessException unavailable(String message) { return new BusinessException(503,message); }
    private record Image(byte[] bytes,String type,String hash) {}
    public record ReadFile(byte[] bytes,String contentType) {}
}

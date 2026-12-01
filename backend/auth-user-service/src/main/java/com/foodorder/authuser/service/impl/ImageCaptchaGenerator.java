package com.foodorder.authuser.service.impl;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.CubicCurve2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * 登录分级挑战用的图形验证码。
 *
 * <p>2026-11-23 复测用两张样本证明旧图（单字体、字符间留白、只有浅灰干扰线）可被直接读出。
 * 这一版针对通用 OCR 的两个前置步骤加成本：二值化后仍留有深色噪声（贯穿曲线、深色噪点），
 * 字符间没有干净的空白列可供切分（字符间距很窄、曲线横穿全宽把字符连成一体、整图正弦扭曲）。
 *
 * <p>它挡不住专门训练的识别模型或多模态大模型，这是已接受的残余风险；
 * 登录侧的账号锁定、账号+IP 与 IP 维度限流仍是主要防线，见 {@code AuthRateLimitServiceImpl}。
 *
 * <p>前端按 120×40 显示，扭曲幅度按这个尺寸下仍能被人读出来选取，调大前先看缩放后的样图。
 */
@Component
public class ImageCaptchaGenerator {
    /**
     * 排除 0/O/1/l/I/2/Z 这些肉眼易混的字符，减少真人重试。
     * 加了扭曲和贯穿线后 4/A、5/S、3/B、6/G、8/S、D/Q、E/F、V/Y 在 120×40 下也开始互认，每组去掉一个。
     * 验证码答错不计入密码失败，但会消耗账号+IP 每分钟 5 次的登录额度，真人连错几次就会被 429。
     * 剩 21 个字符、5 位约 400 万种组合，随机猜测不是这里要防的路径。
     */
    private static final char[] ALPHABET = "36789ACDEHJKMNPRTUVWX".toCharArray();
    private static final int LENGTH = 5;
    private static final int WIDTH = 160;
    private static final int HEIGHT = 60;
    /**
     * 逻辑字体名，容器里只要装了任意一套字体就能映射到实际字形，不依赖具体字体文件。
     * 不用等宽体和斜体：缩到 120×40 后它们让 4/7/A、D/Q 这类字符明显难认。
     */
    private static final String[] FONT_FAMILIES = {Font.SANS_SERIF, Font.SERIF};
    /**
     * 字距只比粗体字宽多几像素，字间缝隙再被曲线连上，连通域切分拿不到单个字符。
     * 更窄会让 R/P、X 这类字符互相压住，缩小显示后真人也认不出（2026-11-25 样图验证过）。
     */
    private static final int GLYPH_STEP = 27;
    private static final int DARK_SPECKLES = 25;
    private static final int LIGHT_SPECKLES = 220;

    private final Random random;

    @Autowired
    public ImageCaptchaGenerator() {
        this(new SecureRandom());
    }

    /** 测试用固定种子复现同一张图；生产路径只走上面的 SecureRandom。 */
    ImageCaptchaGenerator(Random random) {
        this.random = random;
    }

    /** 启动期先画一张丢掉：容器里缺 fontconfig/字体时 AWT 会抛异常，
     *  留到首个真实请求才发现等于线上登录直接挂。与 JwtUtils 的启动期校验同一套路。 */
    @PostConstruct
    void validateRenderingAvailable() {
        try {
            render();
        } catch (Exception e) {
            throw new IllegalStateException("图形验证码渲染不可用（容器可能缺字体）", e);
        }
    }

    public Rendered render() {
        StringBuilder answer = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            answer.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }

        BufferedImage canvas = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintBackground(g);
            paintGlyphs(g, answer);
            paintCrossingCurve(g);
        } finally {
            g.dispose();
        }

        BufferedImage image = warp(canvas);
        paintDarkSpeckles(image);

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", baos);
            String base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
            return new Rendered(answer.toString().toLowerCase(Locale.ROOT), base64);
        } catch (IOException e) {
            throw new IllegalStateException("PNG 编码失败", e);
        }
    }

    /** 浅色底加浅色杂点：只增加纹理，二值化时会被滤掉，不影响阅读。 */
    private void paintBackground(Graphics2D g) {
        g.setColor(new Color(between(236, 255), between(236, 255), between(236, 255)));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        for (int i = 0; i < LIGHT_SPECKLES; i++) {
            g.setColor(new Color(between(175, 225), between(175, 225), between(175, 225)));
            g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT), 1, 1);
        }
    }

    private void paintGlyphs(Graphics2D g, CharSequence answer) {
        AffineTransform base = g.getTransform();
        int startX = (WIDTH - GLYPH_STEP * LENGTH) / 2;
        for (int i = 0; i < answer.length(); i++) {
            g.setFont(new Font(FONT_FAMILIES[random.nextInt(FONT_FAMILIES.length)], Font.BOLD, between(33, 37)));
            g.setColor(darkColor());
            double x = startX + i * GLYPH_STEP + between(-1, 1);
            double y = between(40, 47);
            AffineTransform glyph = new AffineTransform(base);
            glyph.translate(x, y);
            glyph.rotate(Math.toRadians(between(-12, 12)));
            glyph.shear(between(-10, 10) / 100.0, 0);
            g.setTransform(glyph);
            g.drawString(String.valueOf(answer.charAt(i)), 0, 0);
        }
        g.setTransform(base);
    }

    /**
     * 与字符同色系、从左边缘画到右边缘的曲线：二值化后留下来，并保证每一列都有深色像素，
     * 投影切分找不到空白列。只画一条且线宽明显细于粗体笔画：两条时常同时压住 C 的开口、
     * F 的底部这类区分特征，人比 OCR 先认错。控制点限制在上下 10px 以内，扭曲后也不会出界。
     */
    private void paintCrossingCurve(Graphics2D g) {
        g.setColor(darkColor());
        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new CubicCurve2D.Float(
                0, between(18, 42),
                WIDTH / 3f, between(10, 50),
                WIDTH * 2 / 3f, between(10, 50),
                WIDTH, between(18, 42)));
    }

    /**
     * 整图正弦扭曲：列按 x 上下错位、行按 y 左右错位，字形和曲线一起弯，
     * 模板匹配和按行基线对齐都会失准。最近邻取样，越界取边缘像素（都是底色）。
     */
    private BufferedImage warp(BufferedImage source) {
        double verticalAmplitude = between(25, 40) / 10.0;
        double verticalPeriod = between(45, 75);
        double verticalPhase = random.nextDouble() * Math.PI * 2;
        double horizontalAmplitude = between(8, 15) / 10.0;
        double horizontalPeriod = between(28, 40);
        double horizontalPhase = random.nextDouble() * Math.PI * 2;

        BufferedImage target = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) {
            int dx = (int) Math.round(horizontalAmplitude * Math.sin(2 * Math.PI * y / horizontalPeriod + horizontalPhase));
            for (int x = 0; x < WIDTH; x++) {
                int dy = (int) Math.round(verticalAmplitude * Math.sin(2 * Math.PI * x / verticalPeriod + verticalPhase));
                target.setRGB(x, y, source.getRGB(clamp(x + dx, WIDTH), clamp(y + dy, HEIGHT)));
            }
        }
        return target;
    }

    /** 扭曲之后再撒深色噪点，保持 1–2px 的锐利边缘，二值化时会和笔画一起留下。 */
    private void paintDarkSpeckles(BufferedImage image) {
        for (int i = 0; i < DARK_SPECKLES; i++) {
            int rgb = darkColor().getRGB();
            int x = random.nextInt(WIDTH);
            int y = random.nextInt(HEIGHT);
            int size = 1 + random.nextInt(2);
            for (int dy = 0; dy < size; dy++) {
                for (int dx = 0; dx < size; dx++) {
                    image.setRGB(clamp(x + dx, WIDTH), clamp(y + dy, HEIGHT), rgb);
                }
            }
        }
    }

    private Color darkColor() {
        return new Color(between(15, 105), between(15, 105), between(15, 105));
    }

    private int between(int minInclusive, int maxInclusive) {
        return minInclusive + random.nextInt(maxInclusive - minInclusive + 1);
    }

    private static int clamp(int value, int bound) {
        return Math.max(0, Math.min(bound - 1, value));
    }

    public record Rendered(String answer, String base64Image) {
    }
}

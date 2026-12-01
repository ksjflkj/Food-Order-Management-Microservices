package com.foodorder.product.service.impl;

import com.foodorder.product.dto.DishSaveDTO;
import com.foodorder.product.entity.Dish;
import com.foodorder.product.entity.DishSku;
import com.foodorder.product.vo.DishSkuVO;
import com.foodorder.product.vo.MerchantDishVO;
import com.foodorder.product.vo.InternalDishSnapshotVO;
import com.foodorder.product.vo.InternalDishSkuSnapshotVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * 商品实体/DTO → VO 的纯同名字段映射，实现由 MapStruct 编译期生成。
 *
 * <p>categoryName（分类名回查）与 specGroups/skus（规格聚合）由
 * MerchantDishManageServiceImpl 在映射后填充，因此 unmappedTargetPolicy=IGNORE
 * （详见 docs/2026-08-16-代码简化-Lombok引入与推广方案.md 第 9 节）。
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface ProductVoMapper {

    ProductVoMapper INSTANCE = Mappers.getMapper(ProductVoMapper.class);

    MerchantDishVO toMerchantDishVO(Dish dish);

    InternalDishSnapshotVO toInternalSnapshot(Dish dish);

    @Mapping(source = "id", target = "skuId")
    InternalDishSkuSnapshotVO toInternalSkuSnapshot(DishSku sku);

    /** id→skuId 为改名字段，必须显式声明。 */
    @Mapping(source = "id", target = "skuId")
    DishSkuVO toSkuVO(DishSku sku);

    /**
     * 菜品编辑时把 DTO 字段刷到已存在的实体上：不覆盖主键；
     * DTO 里为 null 的字段保留实体旧值（原实现仅对 stock 做了该处理，
     * 其余字段由校验注解保证非空，语义等价）。
     */
    @Mapping(target = "id", ignore = true)
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void copyDishFields(DishSaveDTO dto, @MappingTarget Dish dish);
}

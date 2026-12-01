package com.foodorder.order.service;

import com.foodorder.order.dto.SeckillOrderMaterializeDTO;
import com.foodorder.order.vo.SeckillOrderMaterializationVO;

public interface SeckillOrderMaterializationService {
    SeckillOrderMaterializationVO materialize(SeckillOrderMaterializeDTO dto);

    SeckillOrderMaterializationVO getBySeckillNo(String seckillNo);
}

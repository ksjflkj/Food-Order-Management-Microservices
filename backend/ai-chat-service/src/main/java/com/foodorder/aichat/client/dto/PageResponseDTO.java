package com.foodorder.aichat.client.dto;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PageResponseDTO<T> {
    private List<T> records;

    public static <T> PageResponseDTO<T> of(List<T> records) {
        PageResponseDTO<T> dto = new PageResponseDTO<>();
        dto.setRecords(records);
        return dto;
    }

}

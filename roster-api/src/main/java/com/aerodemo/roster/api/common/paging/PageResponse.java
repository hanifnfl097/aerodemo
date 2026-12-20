package com.aerodemo.roster.api.common.paging;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Paged list in the shape of PRD 12: {@code { content: [...], page: {...} }}. */
public record PageResponse<T>(List<T> content, PageInfo page) {

  @Schema(name = "PageInfo")
  public record PageInfo(
      @Schema(example = "0") int number,
      @Schema(example = "20") int size,
      @Schema(example = "30") long totalElements,
      @Schema(example = "2") int totalPages) {}

  public static <E, T> PageResponse<T> of(Page<E> page, Function<? super E, T> mapper) {
    return new PageResponse<>(
        page.getContent().stream().<T>map(mapper).toList(),
        new PageInfo(
            page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
  }
}

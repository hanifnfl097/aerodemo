package com.aerodemo.roster.api.common.paging;

import com.aerodemo.roster.api.common.error.ApiException;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Paging parameters of PRD 12: {@code ?page=0&size=20&sort=field,asc}. Bound from the query string
 * with {@code @ParameterObject @Valid}. Sorting is limited to one whitelisted field per endpoint.
 */
public record PageQuery(
    @Parameter(description = "Nomor halaman, mulai 0", example = "0") @Min(0) Integer page,
    @Parameter(description = "Ukuran halaman, maksimal 200", example = "20") @Min(1) @Max(200)
        Integer size,
    @Parameter(description = "Kolom dan arah pengurutan, contoh `name,asc`") @Size(max = 60)
        String sort) {

  public static final int DEFAULT_SIZE = 20;

  /**
   * Builds the Spring Data request.
   *
   * @param allowedSorts API sort name to entity property; anything else is VALIDATION_FAILED
   * @param defaultSort used when no sort is given; ties are always broken by id
   */
  public Pageable toPageable(Map<String, String> allowedSorts, Sort defaultSort) {
    Sort order = defaultSort;
    if (sort != null && !sort.isBlank()) {
      String[] parts = sort.split(",", -1);
      String property = allowedSorts.get(parts[0].trim());
      if (property == null || parts.length > 2) {
        throw ApiException.invalid("sort", "sortNotAllowed");
      }
      Sort.Direction direction = Sort.Direction.ASC;
      if (parts.length == 2) {
        String value = parts[1].trim().toLowerCase(Locale.ROOT);
        if (!value.equals("asc") && !value.equals("desc")) {
          throw ApiException.invalid("sort", "sortDirectionInvalid");
        }
        direction = Sort.Direction.fromString(value);
      }
      order = Sort.by(direction, property);
    }
    return PageRequest.of(
        page == null ? 0 : page, size == null ? DEFAULT_SIZE : size, order.and(Sort.by("id")));
  }
}

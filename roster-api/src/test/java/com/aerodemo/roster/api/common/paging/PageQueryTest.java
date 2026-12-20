package com.aerodemo.roster.api.common.paging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.api.common.error.ApiException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PageQueryTest {

  private static final Map<String, String> SORTS = Map.of("name", "fullName");
  private static final Sort DEFAULT = Sort.by("employeeNo");

  @Test
  void defaultsToFirstPageOfTwentyWithDefaultSortAndIdTieBreak() {
    Pageable pageable = new PageQuery(null, null, null).toPageable(SORTS, DEFAULT);

    assertThat(pageable.getPageNumber()).isZero();
    assertThat(pageable.getPageSize()).isEqualTo(20);
    assertThat(pageable.getSort()).isEqualTo(Sort.by("employeeNo").and(Sort.by("id")));
  }

  @Test
  void mapsApiSortNameToPropertyAndDirection() {
    Pageable pageable = new PageQuery(2, 50, "name,DESC").toPageable(SORTS, DEFAULT);

    assertThat(pageable.getPageNumber()).isEqualTo(2);
    assertThat(pageable.getPageSize()).isEqualTo(50);
    assertThat(pageable.getSort().getOrderFor("fullName").getDirection())
        .isEqualTo(Sort.Direction.DESC);
  }

  @Test
  void sortWithoutDirectionIsAscending() {
    Pageable pageable = new PageQuery(0, 20, "name").toPageable(SORTS, DEFAULT);

    assertThat(pageable.getSort().getOrderFor("fullName").getDirection())
        .isEqualTo(Sort.Direction.ASC);
  }

  @Test
  void rejectsUnknownFieldBadDirectionAndExtraParts() {
    for (String sort : new String[] {"passwordHash,asc", "name,up", "name,asc,extra", "fullName"}) {
      assertThatThrownBy(() -> new PageQuery(0, 20, sort).toPageable(SORTS, DEFAULT))
          .as(sort)
          .isInstanceOf(ApiException.class);
    }
  }
}

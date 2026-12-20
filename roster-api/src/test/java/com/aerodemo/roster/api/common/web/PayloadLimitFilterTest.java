package com.aerodemo.roster.api.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiErrors;
import com.aerodemo.roster.api.common.error.PayloadTooLargeException;
import jakarta.servlet.FilterChain;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

/** A body without a declared length is counted while it is read. */
class PayloadLimitFilterTest {

  private static final int LIMIT = 16;

  /** A request that does not announce its length, as with chunked transfer encoding. */
  private static MockHttpServletRequest chunked(int size) {
    MockHttpServletRequest request =
        new MockHttpServletRequest("POST", "/api/v1/roster-periods") {
          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setContent(new byte[size]);
    return request;
  }

  private static PayloadLimitFilter filter() {
    RosterProperties properties = mock(RosterProperties.class, Mockito.RETURNS_DEEP_STUBS);
    Mockito.when(properties.http().maxRequestBody()).thenReturn(DataSize.ofBytes(LIMIT));
    return new PayloadLimitFilter(properties, mock(ApiErrors.class));
  }

  @Test
  void readingPastTheLimitFails() {
    FilterChain chain = (req, res) -> req.getInputStream().readAllBytes();
    assertThatThrownBy(
            () -> filter().doFilter(chunked(LIMIT + 1), new MockHttpServletResponse(), chain))
        .isInstanceOf(PayloadTooLargeException.class);
  }

  @Test
  void bodyAtTheLimitIsReadWhole() throws Exception {
    int[] read = new int[1];
    FilterChain chain =
        (req, res) -> {
          InputStream in = req.getInputStream();
          read[0] = in.readAllBytes().length;
        };
    filter().doFilter(chunked(LIMIT), new MockHttpServletResponse(), chain);
    assertThat(read[0]).isEqualTo(LIMIT);
  }
}

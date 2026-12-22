package com.aerodemo.roster.solver.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

/** ADR 0002: the C++ runtime version is read from the PE version resource. */
class OrToolsNativeTest {

  @Test
  void readsMajorAndMinorFromTheFixedFileInfo() {
    ByteBuffer pe = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
    pe.putInt(16, 0xFEEF04BD);
    pe.putInt(20, 0x00010000);
    pe.putInt(24, (14 << 16) | 36);

    assertThat(OrToolsNative.fileVersion(pe.array())).containsExactly(14, 36);
  }

  @Test
  void noVersionResourceMeansUnknown() {
    assertThat(OrToolsNative.fileVersion(new byte[64])).isNull();
  }
}

package com.example

import com.example.domain.DurationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationParserTest {

  @Test
  fun parsesPlainMinutesAndUnits() {
    assertEquals(3600L, DurationParser.parse("60")?.seconds)
    assertEquals("1h", DurationParser.parse("60")?.label)
    assertEquals(1800L, DurationParser.parse("30m")?.seconds)
    assertEquals("30 min", DurationParser.parse("30m")?.label)
    assertEquals(7200L, DurationParser.parse("2h")?.seconds)
    assertEquals("2h", DurationParser.parse("2h")?.label)
    assertEquals(7L * 86_400L, DurationParser.parse("7d")?.seconds)
    assertEquals("7d", DurationParser.parse("7d")?.label)
  }

  @Test
  fun parsesCompoundDurations() {
    val parsed = DurationParser.parse("1d12h30m")
    assertEquals(86_400L + 12L * 3_600L + 30L * 60L, parsed?.seconds)
    assertEquals("1d 12h 30 min", parsed?.label)
  }

  @Test
  fun clampsToMinimumAndMaximum() {
    assertEquals(60L, DurationParser.parse("15s")?.seconds)
    assertEquals("1 min", DurationParser.parse("15s")?.label)
    assertEquals(365L * 86_400L, DurationParser.parse("999d")?.seconds)
  }

  @Test
  fun rejectsInvalidInputs() {
    assertNull(DurationParser.parse(""))
    assertNull(DurationParser.parse("0"))
    assertNull(DurationParser.parse("-5m"))
    assertNull(DurationParser.parse("2x"))
    assertNull(DurationParser.parse("abc"))
  }
}

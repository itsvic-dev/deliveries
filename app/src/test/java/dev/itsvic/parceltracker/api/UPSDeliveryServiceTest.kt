// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import com.squareup.moshi.Moshi
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UPSDeliveryServiceTest {

  private val adapter = Moshi.Builder().build().adapter(UPSDeliveryService.TrackDetails::class.java)

  @Test
  fun skipsOnlyScansWithoutAUsableTimestamp() {
    val details =
        adapter.fromJson(
            """
      {"shipmentProgressActivities":[
        {"location":"A","activityScan":"pending","gmtDate":"20260201","gmtTime":null},
        {"location":"B","activityScan":"received","gmtDate":"20260201","gmtTime":"01:45:00"},
        {"location":"C","activityScan":"unknown","gmtDate":null,"gmtTime":"02:00:00"},
        {"location":"D","activityScan":"bad date","gmtDate":"20260230","gmtTime":"02:00:00"},
        {"location":"E","activityScan":"sent","gmtDate":"20260131","gmtTime":"23:55:10"}
      ]}
      """
                .trimIndent())!!

    val scans = details.history(ZoneId.of("America/New_York")) { it }
    assertEquals(listOf("received", "sent"), scans.map { it.description })
    assertEquals(LocalDateTime.of(2026, 1, 31, 20, 45), scans.first().time)
    assertEquals("E", scans.last().location)
  }

  @Test
  fun convertsAtTheInstantOfTheScanAcrossDaylightSavingChanges() {
    val details =
        adapter.fromJson(
            """{"shipmentProgressActivities":[{"location":"A","activityScan":"sent","gmtDate":"20260308","gmtTime":"06:30:00"}]}""")!!
    val scan = details.history(ZoneId.of("America/New_York")) { it }.single()
    assertEquals(LocalDateTime.of(2026, 3, 8, 1, 30), scan.time)
  }

  @Test
  fun noDatedScansUsesTheNoDataPath() {
    for (json in
        listOf(
            "{}",
            """{"shipmentProgressActivities":[]}""",
            """{"shipmentProgressActivities":[{"location":"A","activityScan":"pending"}]}""")) {
      val details = adapter.fromJson(json)!!
      assertThrows(ParcelNonExistentException::class.java) {
        details.history(ZoneOffset.UTC) { it }
      }
    }
  }
}

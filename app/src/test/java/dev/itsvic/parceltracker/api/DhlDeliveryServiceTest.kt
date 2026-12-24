// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test

class DhlDeliveryServiceTest {

  private val adapter =
      Moshi.Builder().build().adapter(DhlDeliveryService.ShipmentsResponse::class.java)

  @Test
  fun missingStatusAddressDoesNotDiscardEvents() {
    val data =
        adapter
            .fromJson(
                """
      {"shipments":[{"id":"test","service":"express",
        "status":{"status":"447","statusCode":"transit","timestamp":"2026-06-23T10:30:00","location":{}},
        "events":[
          {"status":"447","statusCode":"transit","timestamp":"2026-06-23T10:30:00","location":{"address":null}},
          {"status":"sent","statusCode":"transit","timestamp":"2026-06-22T08:20:00",
           "location":{"address":{"postalCode":"10115","addressLocality":"Berlin"}}}
        ]
      }]}
      """
                    .trimIndent())!!
            .shipments
            .single()
    assertEquals("Unknown location", data.status.locationLabel())
    assertEquals(listOf("Unknown location", "10115 Berlin"), data.events.map { it.locationLabel() })
  }

  @Test
  fun formatsPartialLocationsWithoutNullOrExtraSpaces() {
    val event = DhlDeliveryService.Event(null, null, "sent", "transit", "2026-06-22T08:20:00")
    assertEquals("Unknown location", event.locationLabel())
    fun label(city: String?, code: String?) =
        event
            .copy(
                location = DhlDeliveryService.EventLocation(DhlDeliveryService.Address(city, code)))
            .locationLabel()
    assertEquals("London", label("London", null))
    assertEquals("10115", label(null, "10115"))
    assertEquals("Paris", label("Paris", " "))
    assertEquals("Unknown location", label("", null))
  }
}

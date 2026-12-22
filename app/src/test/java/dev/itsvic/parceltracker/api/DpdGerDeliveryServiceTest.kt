// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DpdGerDeliveryServiceTest {

  private val adapter =
      Moshi.Builder().build().adapter(DpdGerDeliveryService.ParcelLifeCycleResponse::class.java)

  @Test
  fun missingLifecycleOrUndatedHistoryIsNoData() {
    for (json in
        listOf(
            "{}",
            """{"parcelLifeCycleData":null}""",
            """{"parcelLifeCycleData":{}}""",
            """{"parcelLifeCycleData":{"statusInfo":[]}}""",
            """{"parcelLifeCycleData":{"statusInfo":[{"label":"sent","status":"ACCEPTED",
           "isCurrentStatus":true,"statusHasBeenReached":true,"date":null}]}}""")) {
      val response = adapter.fromJson(json)!!
      assertThrows(ParcelNonExistentException::class.java) { response.toParcel("test") }
    }
  }

  @Test
  fun missingCurrentMarkerKeepsTheDatedEvents() {
    val response =
        adapter.fromJson(
            """
      {"parcelLifeCycleData":{"statusInfo":[
        {"label":"sent","status":"ACCEPTED","isCurrentStatus":false,
         "statusHasBeenReached":true,"date":"05.09.2025, 08:15"},
        {"label":"incomplete","status":"ACCEPTED",
         "statusHasBeenReached":true,"date":"pending"},
        {"label":"on its way","status":"ON_THE_ROAD","isCurrentStatus":false,
         "statusHasBeenReached":true,"date":"05.09.2025, 12:15"},
        {"label":"delivery","status":"DELIVERED","isCurrentStatus":false,
         "statusHasBeenReached":false,"date":null}
      ]}}
      """
                .trimIndent())!!
    val parcel = response.toParcel("test")
    assertEquals(Status.Unknown, parcel.currentStatus)
    assertEquals(listOf("on its way", "sent"), parcel.history.map { it.description })
  }

  @Test
  fun currentStatusDoesNotRequireItsOwnTimestamp() {
    val response =
        adapter.fromJson(
            """
      {"parcelLifeCycleData":{"statusInfo":[
        {"label":"sent","status":"ACCEPTED","isCurrentStatus":false,
         "statusHasBeenReached":true,"date":"05.09.2025, 08:15"},
        {"label":"delivery","status":"OUT_FOR_DELIVERY","isCurrentStatus":true,
         "statusHasBeenReached":true,"date":null}
      ]}}
      """
                .trimIndent())!!
    val parcel = response.toParcel("test")
    assertEquals(Status.OutForDelivery, parcel.currentStatus)
    assertEquals("sent", parcel.history.single().description)
  }
}

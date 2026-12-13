// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import android.os.LocaleList
import com.squareup.moshi.JsonClass
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Shared client for La Poste's unified tracking API, which serves Colissimo and Chronopost (among
 * others). It only fetches the raw shipment; each service builds its own [Parcel] from it, since
 * the response layout differs between them.
 */
internal object LaPosteApi {
  suspend fun getShipment(trackingId: String): Shipment {
    val language = LocaleList.getDefault().get(0).language

    val resp =
        try {
          service.getShipments(trackingId, language)
        } catch (_: HttpException) {
          try {
            // Not every product supports every language (Chronopost only has fr, en and de)
            service.getShipments(trackingId, "en")
          } catch (_: HttpException) {
            throw ParcelNonExistentException()
          }
        }

    if (resp.isEmpty()) throw ParcelNonExistentException()
    return resp[0].shipment
  }

  /** Maps La Poste's unified event codes, which are shared by all of its products. */
  fun mapEventCode(serviceName: String, code: String): Status =
      when (code) {
        "DR1" -> Status.Preadvice // Delivery declaration received
        "DR2" -> Status.DeliveryFailure // Issue during preparation
        "PC1" -> Status.InWarehouse // Handled
        "PC2" -> Status.InWarehouse // Handled in the expediting country
        "ET1" -> Status.InTransit // Processing
        "ET2" -> Status.InTransit // Processing in the expediting country
        "ET3" -> Status.InTransit // Processing in the destination country
        "ET4" -> Status.InTransit // Processing in a transit country
        "EP1" -> Status.InWarehouse // Waiting for presentation (sorted at the delivery agency)
        "DO1" -> Status.Customs // Entered customs
        "DO2" -> Status.Customs // Out of customs
        "DO3" -> Status.Customs // Held in customs
        "MD1" -> Status.OutForDelivery // With the delivery driver (seen on Chronopost)
        "MD2" -> Status.OutForDelivery // Distributing
        "ND1" -> Status.DeliveryFailure // Impossible to distribute
        "AG1" -> Status.AwaitingPickup // Awaiting pickup at counter
        "RE1" -> Status.DeliveryFailure // Returned to the expeditor
        "DI0" -> Status.Delivered // Distributed in lot
        "DI1" -> Status.Delivered // Distributed
        "DI2" -> Status.DeliveryFailure // Distributed to the expeditor (If sent back I suppose)
        "DI3" -> Status.OutForDelivery // Delayed (This probably means still distributing)
        "ID0" -> Status.Customs // Customs information
        // PB1 (Issue in progress), PB2 (Issue resolved)
        // Ignored as unknown statuses, these errors are mid process statuses so
        // it shouldn't be a big deal
        else -> logUnknownStatus(serviceName, code)
      }

  fun parseDate(date: String): LocalDateTime =
      ZonedDateTime.parse(date).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()

  private val retrofit =
      Retrofit.Builder()
          .baseUrl("https://www.laposte.fr/ssu/sun/back/suivi-unifie/")
          .client(api_client)
          .addConverterFactory(api_factory)
          .build()
  private val service = retrofit.create(API::class.java)

  private interface API {
    @GET("{id}")
    suspend fun getShipments(
        @Path("id") trackingId: String,
        @Query("lang") lang: String = "en_GB"
    ): List<ShipmentResponse>
  }

  @JsonClass(generateAdapter = true)
  internal data class ShipmentResponse(
      val shipment: Shipment,
  )

  @JsonClass(generateAdapter = true)
  internal data class Shipment(
      val idShip: String,
      // Both Colissimo and Chronopost list every event here. (Chronopost also has a
      // `timeline`, but its steps carry no dates or event codes.)
      val event: List<Event> = listOf(),
  )

  @JsonClass(generateAdapter = true)
  internal data class Event(
      val code: String,
      val label: String,
      val date: String,
      val order: Int,
      // Chronopost events do not have the fields below
      val type: String = "",
      val group: String = "",
      val country: String = "",
  )
}

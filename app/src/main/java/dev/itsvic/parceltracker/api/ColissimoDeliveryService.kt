// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import android.content.Context
import dev.itsvic.parceltracker.R

object ColissimoDeliveryService : DeliveryService {
  override val nameResource: Int = R.string.service_colissimo
  override val acceptsPostCode: Boolean = false
  override val requiresPostCode: Boolean = false
  override val requiresApiKey: Boolean = false

  override fun acceptsFormat(trackingId: String): Boolean {
    val parcelFormat = """^[A-Za-z0-9]{11,15}$""".toRegex()
    return parcelFormat.accepts(trackingId)
  }

  override suspend fun getParcel(
      context: Context,
      trackingId: String,
      postalCode: String?
  ): Parcel {
    val shipment = LaPosteApi.getShipment(trackingId)
    val events = shipment.event.sortedByDescending { it.order }

    val status =
        events.firstOrNull()?.let { LaPosteApi.mapEventCode("Colissimo", it.code) }
            ?: Status.Unknown

    val history =
        events.map { ParcelHistoryItem(it.label, LaPosteApi.parseDate(it.date), it.country) }

    return Parcel(shipment.idShip, history, status)
  }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import android.content.Context
import dev.itsvic.parceltracker.R

object ChronopostDeliveryService : DeliveryService {
  override val nameResource: Int = R.string.service_chronopost
  override val acceptsPostCode: Boolean = false
  override val requiresPostCode: Boolean = false
  override val requiresApiKey: Boolean = false

  // Chronopost tracking numbers follow the S10 layout, e.g. XU123456789FR
  override fun acceptsFormat(trackingId: String): Boolean = emsFormat.accepts(trackingId)

  override suspend fun getParcel(
      context: Context,
      trackingId: String,
      postalCode: String?
  ): Parcel {
    val shipment = LaPosteApi.getShipment(trackingId)

    // Chronopost only exposes the latest event (with a proper code and date) in `event`.
    // Its full history lives in `timeline`, but those steps carry neither dates nor codes,
    // so they can't be turned into history items.
    val events = shipment.event.sortedByDescending { it.order }

    val status =
        events.firstOrNull()?.let { LaPosteApi.mapEventCode("Chronopost", it.code) }
            ?: Status.Unknown

    val history = events.map { ParcelHistoryItem(it.label, LaPosteApi.parseDate(it.date), "") }

    return Parcel(shipment.idShip, history, status)
  }
}

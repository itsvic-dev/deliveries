// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.api

import android.os.LocaleList
import com.squareup.moshi.JsonClass
import dev.itsvic.parceltracker.R
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path

// Reverse-engineered private API used by dragonflyshipping.nl's tracking page. The official API
// (developers.intelcomexpress.com) requires a client account and uses different status codes.
//
// acceptsFormat is deliberately not implemented: tracking ID prefixes are chosen by each merchant,
// so there is no format that identifies Dragonfly.
object DragonflyDeliveryService : DeliveryService {
  override val nameResource: Int = R.string.service_dragonfly
  override val acceptsPostCode: Boolean = false
  override val requiresPostCode: Boolean = false

  override suspend fun getParcel(trackingId: String, postCode: String?): Parcel {
    val resp =
        try {
          service.getTracking(trackingId)
        } catch (_: HttpException) {
          throw ParcelNonExistentException()
        }

    // unknown parcels are reported as HTTP 200 with success = false
    val result = resp.data?.result
    val lastStatus = result?.last_status
    if (!resp.success || lastStatus == null) throw ParcelNonExistentException()

    // the site only ships nl and en translations; anything else falls back to English
    val language = if (LocaleList.getDefault().get(0).language == "nl") "nl" else "en"

    val history =
        (result.status_list ?: listOf(lastStatus))
            .filter { it.hidden != true }
            .ifEmpty { listOf(lastStatus) }
            .sortedByDescending { it.timestamp }
            .map {
              ParcelHistoryItem(
                  getDescription(it, language),
                  localDateFromMilli(it.timestamp),
                  getLocation(it.package_location?.address))
            }

    val status = getStatus(lastStatus)

    val properties = mutableMapOf<Int, String>()
    // the top-level "eta" is an internal estimate the site doesn't show, so only use the public one
    if (lastStatus.showEta == true && lastStatus.isDelivered != true) {
      result.public_eta
          ?.let { it.to ?: it.from }
          ?.let { formatEta(it, lastStatus.etaType) }
          ?.let { properties[R.string.property_eta] = it }
    }

    return Parcel(trackingId, history, status, properties)
  }

  // There is no public list of these codes, so only the ones seen in real responses are mapped. For
  // the rest, step is the position on the site's progress bar, negative if something went wrong.
  private fun getStatus(status: TrackingStatus): Status {
    val step = status.step
    return when {
      status.status == 602 -> Status.PickedUp
      status.status == 650 -> Status.AwaitingPickup
      status.isDelivered == true -> Status.Delivered
      step != null && step < 0 -> Status.DeliveryFailure
      status.status == 105 || status.status == 106 -> Status.InWarehouse
      step == 1 -> Status.Preadvice
      step == 2 -> Status.InTransit
      step == 3 -> Status.OutForDelivery
      else -> logUnknownStatus("Dragonfly", "status=${status.status} step=$step")
    }
  }

  private fun getDescription(status: TrackingStatus, language: String): String {
    val labels = status.labels?.shortLabel
    val text =
        labels?.get(language)?.ifBlank { null }
            ?: labels?.get("en")?.ifBlank { null }
            ?: status.label
            ?: ""
    // labels can contain [link <url>]text[/link] markup
    return linkRegex.replace(text, "$1")
  }

  private fun getLocation(address: Address?): String =
      listOfNotNull(address?.city, address?.state, address?.country)
          .filter { it.isNotBlank() }
          .joinToString(", ")

  private fun formatEta(eta: String, etaType: String?): String? {
    val time =
        try {
          OffsetDateTime.parse(eta).atZoneSameInstant(ZoneId.systemDefault())
        } catch (_: DateTimeParseException) {
          return null
        }
    return time.format(
        if (etaType == "time") DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        else DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT))
  }

  private val linkRegex = """\[link .+?](.+?)\[/link]""".toRegex(RegexOption.IGNORE_CASE)

  private val retrofit =
      Retrofit.Builder()
          .baseUrl("https://dragonflyshipping.nl/cfworker/v3/")
          .client(api_client)
          .addConverterFactory(api_factory)
          .build()
  private val service = retrofit.create(API::class.java)

  private interface API {
    @GET("tracking/{id}/") suspend fun getTracking(@Path("id") id: String): TrackingResponse
  }

  @JsonClass(generateAdapter = true)
  internal data class TrackingResponse(val success: Boolean, val data: TrackingData?)

  @JsonClass(generateAdapter = true) internal data class TrackingData(val result: TrackingResult?)

  @JsonClass(generateAdapter = true)
  internal data class TrackingResult(
      val last_status: TrackingStatus?,
      val status_list: List<TrackingStatus>?,
      val public_eta: PublicEta?,
  )

  @JsonClass(generateAdapter = true)
  internal data class PublicEta(val from: String?, val to: String?)

  @JsonClass(generateAdapter = true)
  internal data class TrackingStatus(
      val timestamp: Long,
      val status: Int?,
      val step: Int?,
      val label: String?,
      val labels: Labels?,
      val hidden: Boolean?,
      val isDelivered: Boolean?,
      val showEta: Boolean?,
      val etaType: String?,
      val package_location: PackageLocation?,
  )

  @JsonClass(generateAdapter = true)
  internal data class Labels(val shortLabel: Map<String, String?>?)

  @JsonClass(generateAdapter = true) internal data class PackageLocation(val address: Address?)

  @JsonClass(generateAdapter = true)
  internal data class Address(val city: String?, val state: String?, val country: String?)
}

package dev.itsvic.parceltracker.api

import com.squareup.moshi.JsonClass
import dev.itsvic.parceltracker.R
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path

object DpdGerDeliveryService : DeliveryService {
  override val nameResource: Int
    get() = R.string.service_dpd_ger

  override val acceptsPostCode: Boolean
    get() = false

  override val requiresPostCode: Boolean
    get() = false

  override suspend fun getParcel(trackingId: String, postCode: String?): Parcel {
    val resp =
        try {
          service.getShipment(trackingId)
        } catch (_: HttpException) {
          throw ParcelNonExistentException()
        }

    return resp.parcellifecycleResponse.toParcel(trackingId)
  }

  private val retrofit =
      Retrofit.Builder()
          .baseUrl("https://tracking.dpd.de/rest/plc/en_DE/")
          .client(api_client)
          .addConverterFactory(api_factory)
          .build()

  private val service = retrofit.create(API::class.java)

  private interface API {
    @GET("{id}") suspend fun getShipment(@Path("id") trackingId: String): ParcelData
  }

  @JsonClass(generateAdapter = true)
  internal data class ParcelData(val parcellifecycleResponse: ParcelLifeCycleResponse)

  @JsonClass(generateAdapter = true)
  internal data class ParcelLifeCycleResponse(val parcelLifeCycleData: ParcelLifeCycleData?) {
    fun toParcel(trackingId: String): Parcel {
      val statuses = parcelLifeCycleData?.statusInfo ?: throw ParcelNonExistentException()
      val status =
          when (val current = statuses.find { it.isCurrentStatus == true }?.status) {
            null -> Status.Unknown
            "ACCEPTED" -> Status.Preadvice
            "ON_THE_ROAD" -> Status.InTransit
            "HANDOVER_CONSIGNOR_TO_PARCELSHOP",
            "AT_DELIVERY_DEPOT" -> Status.InWarehouse
            "OUT_FOR_DELIVERY" -> Status.OutForDelivery
            "DELIVERED" -> Status.Delivered
            else -> logUnknownStatus("DPD Germany", current)
          }

      val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")
      val history =
          statuses.asReversed().mapNotNull {
            if (!it.statusHasBeenReached || it.date.isNullOrBlank()) return@mapNotNull null
            val time =
                try {
                  LocalDateTime.parse(it.date, formatter)
                } catch (_: DateTimeParseException) {
                  return@mapNotNull null
                }
            ParcelHistoryItem(it.label, time, it.location)
          }
      if (history.isEmpty()) throw ParcelNonExistentException()
      return Parcel(trackingId, history, status)
    }
  }

  @JsonClass(generateAdapter = true)
  internal data class ParcelLifeCycleData(
      val statusInfo: List<StatusInfo>?,
  )

  @JsonClass(generateAdapter = true)
  internal data class StatusInfo(
      val status: String,
      val label: String,
      val statusHasBeenReached: Boolean,
      val isCurrentStatus: Boolean?,
      val location: String = "Unknown",
      val date: String?
  )
}

package dev.itsvic.parceltracker.db

import androidx.room.withTransaction
import dev.itsvic.parceltracker.ParcelApplication
import dev.itsvic.parceltracker.api.ParcelHistoryItem as Scan

suspend fun AppDatabase.archiveParcel(id: Int, scans: List<Scan>) {
  withTransaction {
    if (parcelDao().setArchived(id, true) == 0) return@withTransaction
    // An edit in an older version could leave a previous snapshot on an active parcel.
    parcelHistoryDao().deleteByParcelId(ParcelId(id))
    parcelHistoryDao()
        .insert(
            scans.map {
              ParcelHistoryItem(
                  parcelId = id,
                  description = it.description,
                  time = it.time,
                  location = it.location)
            })
  }
}

suspend fun AppDatabase.unarchiveParcel(id: Int) {
  withTransaction {
    if (parcelDao().setArchived(id, false) != 0) parcelHistoryDao().deleteByParcelId(ParcelId(id))
  }
}

suspend fun deleteParcel(parcel: Parcel) {
  val db = ParcelApplication.db
  val parcelId = ParcelId(parcel.id)
  db.parcelDao().delete(parcel)
  db.parcelStatusDao().deleteByParcelId(parcelId)
  db.parcelHistoryDao().deleteByParcelId(parcelId)
}

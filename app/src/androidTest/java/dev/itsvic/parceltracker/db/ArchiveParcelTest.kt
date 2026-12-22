// SPDX-License-Identifier: GPL-3.0-or-later
package dev.itsvic.parceltracker.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.itsvic.parceltracker.api.Service
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveParcelTest {
  private val db =
      Room.inMemoryDatabaseBuilder(
              ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
          .build()
  private val parcel =
      Parcel(humanName = "Book", parcelId = "AB123", postalCode = null, service = Service.DHL)

  @After fun close() = db.close()

  @Test
  fun archivingReplacesStaleRowsAndUnarchivingOnlyClearsThisParcel() = runBlocking {
    val id = db.parcelDao().insert(parcel.copy(archivePromptDismissed = true)).toInt()
    val other = db.parcelDao().insert(parcel.copy(parcelId = "OTHER")).toInt()
    val time = LocalDateTime.of(2026, 1, 2, 14, 0)
    val scan = dev.itsvic.parceltracker.api.ParcelHistoryItem("Sent", time, "Berlin")
    db.parcelHistoryDao()
        .insert(
            listOf(
                ParcelHistoryItem(parcelId = id, description = "Old", time = time, location = "")))
    db.archiveParcel(other, listOf(scan))
    db.archiveParcel(id, listOf(scan))
    db.archiveParcel(id, listOf(scan))
    assertEquals("Sent", db.parcelHistoryDao().getAllById(id).first().single().description)
    assertTrue(db.parcelDao().getById(id).first().isArchived)
    db.unarchiveParcel(id)
    val active = db.parcelDao().getById(id).first()
    assertFalse(active.isArchived)
    assertFalse(active.archivePromptDismissed)
    assertTrue(db.parcelHistoryDao().getAllById(id).first().isEmpty())
    assertEquals(1, db.parcelHistoryDao().getAllById(other).first().size)
    db.archiveParcel(id, listOf(scan, scan))
    assertEquals(2, db.parcelHistoryDao().getAllById(id).first().size)
  }
}

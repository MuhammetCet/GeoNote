package com.example.geonote.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes_table ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE notes_table ADD COLUMN isPublic INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE notes_table SET isSynced = 0")
    }
}

// Kapak fotoğrafı sütunları. Varsayılanlar NoteEntity ile aynı olmalı (CoverRepositoryTest denetler).
val MIGRATION_2_3_SQL = listOf(
    "ALTER TABLE notes_table ADD COLUMN thumb TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE notes_table ADD COLUMN photoVersion INTEGER NOT NULL DEFAULT 0"
)

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_2_3_SQL.forEach { db.execSQL(it) }
    }
}

// İnceleme durumu (onay bekliyor / yayından kaldırıldı)
val MIGRATION_3_4_SQL = listOf("ALTER TABLE notes_table ADD COLUMN review TEXT NOT NULL DEFAULT ''")

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_3_4_SQL.forEach { db.execSQL(it) }
    }
}

package com.example.geonote.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.geonote.data.model.NoteEntity

@Database(entities = [NoteEntity::class], version = 3, exportSchema = false)
abstract class GeoNoteDataBase : RoomDatabase() {

    abstract fun getNoteDao() : GeoNoteDao

}
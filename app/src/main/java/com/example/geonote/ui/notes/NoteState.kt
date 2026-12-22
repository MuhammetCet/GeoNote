package com.example.geonote.ui.notes

import com.example.geonote.data.model.NoteEntity

sealed class NoteState {

    object Loading : NoteState()

    data class Success(val noteList: List<NoteEntity>) : NoteState()

    data class Error(val message : String) : NoteState()


}
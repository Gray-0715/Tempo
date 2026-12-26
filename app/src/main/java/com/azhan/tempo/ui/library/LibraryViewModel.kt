package com.azhan.tempo.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.azhan.tempo.TempoApp
import com.azhan.tempo.data.ExerciseEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as TempoApp).container.repository

    val exercises: StateFlow<List<ExerciseEntity>> = repo.observeExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, videoUri: Uri) {
        if (name.isBlank()) return
        viewModelScope.launch { repo.addExercise(name, videoUri.toString()) }
    }

    /** Renames an exercise and/or swaps its clip. */
    fun update(exercise: ExerciseEntity, name: String, videoUri: Uri) {
        if (name.isBlank()) return
        viewModelScope.launch { repo.updateExercise(exercise, name, videoUri.toString()) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteExercise(id) }
    }
}

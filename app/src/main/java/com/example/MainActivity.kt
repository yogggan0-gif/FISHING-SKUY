package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.FirebaseGameRepository
import com.example.data.LocalSaveRepository
import com.example.data.attemptAutoSignIn
import com.example.data.signOutGoogle
import com.example.engine.AudioManager
import com.example.ui.FishingHudScreen
import com.example.ui.theme.Mancing3DTheme
import com.example.viewmodel.GameViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Mancing3DTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val credentialManager = remember(context) { CredentialManager.create(context) }

                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose { Firebase.auth.removeAuthStateListener(listener) }
                }

                // Silent auto sign-in attempt on launch (falls back gracefully to Offline Mode)
                LaunchedEffect(Unit) {
                    attemptAutoSignIn(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                        onUnauthenticated = { /* Seamless offline mode active */ },
                        scope = scope
                    )
                }

                val gameViewModel: GameViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY])
                            val dbId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(dbId)
                            GameViewModel(
                                localRepo = LocalSaveRepository(app),
                                firebaseRepo = FirebaseGameRepository(db),
                                audioManager = AudioManager()
                            )
                        }
                    }
                )

                LaunchedEffect(currentUser?.uid) {
                    gameViewModel.onAuthChanged(
                        userId = currentUser?.uid,
                        displayName = currentUser?.displayName
                    )
                }

                val state by gameViewModel.uiState.collectAsStateWithLifecycle()

                FishingHudScreen(
                    state = state,
                    viewModel = gameViewModel,
                    onSignOutRequested = {
                        signOutGoogle(credentialManager, scope) {
                            currentUser = null
                        }
                    },
                    onAuthSuccess = {
                        currentUser = Firebase.auth.currentUser
                    },
                    onAuthError = { err ->
                        gameViewModel.onAuthChanged(null, null)
                    }
                )
            }
        }
    }
}

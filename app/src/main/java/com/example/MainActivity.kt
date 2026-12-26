package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.data.PilotRepository
import com.example.ui.AuthScreen
import com.example.ui.FlightHudScreen
import com.example.ui.HubScaffold
import com.example.ui.MainViewModel
import com.example.ui.theme.AvionSimulatorTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AvionSimulatorTheme {
                AvionSimulatorRoot()
            }
        }
    }
}

@Composable
private fun AvionSimulatorRoot() {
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

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        val displayName = user.displayName ?: "Piloto"
        key(uid) {
            val appContext = context.applicationContext
            val repository = remember(uid) { PilotRepository(appContext) }
            val vm: MainViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer { MainViewModel(uid, displayName, repository) }
                }
            )
            val activeFlight by vm.activeFlight.collectAsStateWithLifecycle()
            val flight = activeFlight
            if (flight == null) {
                HubScaffold(
                    viewModel = vm,
                    onSignedOut = { currentUser = null }
                )
            } else {
                FlightHudScreen(
                    config = flight,
                    onSaveSummary = { summary, cb -> vm.saveFlightSummary(summary, cb) },
                    onExitToHub = { vm.exitFlight() }
                )
            }
        }
    }
}

package com.alex.murmure

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alex.murmure.auth.AuthState
import com.alex.murmure.auth.AuthViewModel
import com.alex.murmure.call.CallManager
import com.alex.murmure.call.CallPhase
import com.alex.murmure.call.CallService
import com.alex.murmure.data.UserRepository
import com.alex.murmure.ui.screens.CallScreen
import com.alex.murmure.ui.screens.FriendsScreen
import com.alex.murmure.ui.screens.HistoryScreen
import com.alex.murmure.ui.screens.PseudoScreen
import com.alex.murmure.ui.screens.SignInScreen
import com.google.firebase.appdistribution.FirebaseAppDistribution
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import com.alex.murmure.ui.theme.MurmureTheme
import com.alex.murmure.ui.theme.NightBg
import com.alex.murmure.ui.theme.Violet

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CallManager.init(this)
        setContent {
            MurmureTheme {
                Surface(Modifier.fillMaxSize()) { AppRoot() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Propose la dernière version publiée (jamais pendant un appel).
        if (CallManager.state.value.phase != CallPhase.IDLE) return
        val distribution = FirebaseAppDistribution.getInstance()
        // La connexion « testeur » n'est proposée qu'une fois : sans ce garde-fou, Firebase
        // la redemande à chaque retour dans l'app tant qu'elle n'est pas faite.
        val prefs = getSharedPreferences("updates", MODE_PRIVATE)
        if (distribution.isTesterSignedIn || !prefs.getBoolean("signInAsked", false)) {
            prefs.edit().putBoolean("signInAsked", true).apply()
            distribution.updateIfNewReleaseAvailable()
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val vm: AuthViewModel = viewModel()
    val state by vm.state.collectAsState()
    val error by vm.error.collectAsState()
    val busy by vm.busy.collectAsState()

    val callState by CallManager.state.collectAsState()

    // Permissions micro + notifications
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingCall by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    val repo = remember { UserRepository() }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        micGranted = result[Manifest.permission.RECORD_AUDIO] == true
        // Si un appel était en attente de permission, on le lance maintenant.
        pendingCall?.let { (uid, pseudo) ->
            if (micGranted) CallManager.startCall(uid, pseudo)
            pendingCall = null
        }
    }

    fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    // Quand l'utilisateur est prêt : service « joignable », permissions, présence, token push.
    LaunchedEffect(state) {
        if (state is AuthState.Ready) {
            if (!micGranted) permLauncher.launch(requiredPermissions())
            CallService.start(context)
            runCatching { repo.setOnline(true) }
            runCatching {
                val token = FirebaseMessaging.getInstance().token.await()
                repo.updateFcmToken(token)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = state,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "auth"
        ) { s ->
            when (s) {
                AuthState.Loading -> Box(
                    Modifier.fillMaxSize().background(NightBg),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = Violet) }

                AuthState.SignedOut ->
                    SignInScreen(busy = busy, error = error, onSignIn = vm::signIn)

                AuthState.NeedsPseudo ->
                    PseudoScreen(busy = busy, error = error, onValidate = vm::savePseudo)

                AuthState.Ready ->
                    if (showHistory) {
                        HistoryScreen(onBack = { showHistory = false })
                    } else {
                        FriendsScreen(
                            onSignOut = {
                                CallService.stop(context)
                                CallManager.goOffline()
                                vm.signOut()
                            },
                            onStartCall = { friend ->
                                if (micGranted) CallManager.startCall(friend.uid, friend.pseudo)
                                else {
                                    pendingCall = friend.uid to friend.pseudo
                                    permLauncher.launch(requiredPermissions())
                                }
                            },
                            onOpenHistory = { showHistory = true }
                        )
                    }
            }
        }

        // Superpose l'écran d'appel dès qu'il se passe quelque chose.
        if (callState.phase != CallPhase.IDLE) {
            CallScreen(
                state = callState,
                onTalkStart = { CallManager.setTalking(true) },
                onTalkStop = { CallManager.setTalking(false) },
                onHangUp = { CallManager.hangUp() },
                onAccept = { CallManager.acceptPending() },
                onDecline = { CallManager.declinePending() },
            )
        }
    }
}

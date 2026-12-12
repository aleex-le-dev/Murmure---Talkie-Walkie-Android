package com.alex.murmure

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alex.murmure.auth.AuthState
import com.alex.murmure.auth.AuthViewModel
import com.alex.murmure.call.CallManager
import com.alex.murmure.call.CallPhase
import com.alex.murmure.call.CallService
import com.alex.murmure.data.UserRepository
import com.alex.murmure.ui.screens.CallScreen
import com.alex.murmure.ui.screens.HomeScreen
import com.alex.murmure.ui.screens.PseudoScreen
import com.alex.murmure.ui.screens.SignInScreen
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.alex.murmure.ui.theme.MurmureTheme
import com.alex.murmure.ui.theme.ThemeSetting

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_ANSWER = "com.alex.murmure.ANSWER"
        const val ACTION_MESSAGES = "com.alex.murmure.MESSAGES"
    }

    /** Appel auquel répondre, demandé par le bouton « Répondre » de la notification. */
    private var answerCallId by mutableStateOf<String?>(null)

    /** Demandé en touchant la notification d'un message. */
    private var openMessages by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CallManager.init(this)
        ThemeSetting.load(this)
        // Un appel s'affiche par-dessus l'écran verrouillé ; le reste de l'app, jamais.
        lifecycleScope.launch {
            CallManager.state.collect { showOverLockScreen(it.phase != CallPhase.IDLE) }
        }
        setContent {
            MurmureTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(
                        answerCallId, onAnswerHandled = { answerCallId = null },
                        openMessages, onMessagesOpened = { openMessages = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Ici et pas avant : l'app doit être visible pour avoir droit au micro.
        if (intent?.action == ACTION_ANSWER) {
            answerCallId = intent.getStringExtra(CallService.EXTRA_CALL_ID)
            setIntent(Intent())
        }
        if (intent?.action == ACTION_MESSAGES) {
            openMessages = true
            setIntent(Intent())
        }
    }

    private fun showOverLockScreen(show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
            setTurnScreenOn(show)
        } else {
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (show) window.addFlags(flags) else window.clearFlags(flags)
        }
    }
}

@Composable
private fun AppRoot(
    answerCallId: String?, onAnswerHandled: () -> Unit,
    openMessages: Boolean, onMessagesOpened: () -> Unit,
) {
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
    var pendingAnswer by remember { mutableStateOf<String?>(null) }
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
        // Sans micro, on répond quand même : on continue au moins d'entendre l'autre.
        pendingAnswer?.let { CallManager.reply(it); pendingAnswer = null }
    }

    fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun answer(callId: String) {
        if (micGranted) CallManager.reply(callId)
        else {
            pendingAnswer = callId
            permLauncher.launch(requiredPermissions())
        }
    }

    LaunchedEffect(answerCallId) {
        answerCallId?.let { answer(it); onAnswerHandled() }
    }

    // Quand l'utilisateur est prêt : service « joignable », permissions, présence, token push.
    LaunchedEffect(state) {
        if (state is AuthState.Ready) {
            // Sans notifications, le téléphone ne peut pas sonner.
            val missing = requiredPermissions().any {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing) permLauncher.launch(requiredPermissions())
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
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }

                AuthState.SignedOut ->
                    SignInScreen(busy = busy, error = error, onSignIn = vm::signIn)

                AuthState.NeedsPseudo ->
                    PseudoScreen(busy = busy, error = error, onValidate = vm::savePseudo)

                AuthState.Ready ->
                    HomeScreen(
                        openMessages = openMessages, onMessagesOpened = onMessagesOpened,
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
                        }
                    )
            }
        }

        if (state is AuthState.Ready) FullScreenCallPrompt()

        // Superpose l'écran d'appel dès qu'il se passe quelque chose.
        if (callState.phase != CallPhase.IDLE) {
            CallScreen(
                state = callState,
                onHangUp = { CallManager.hangUp() },
                onAccept = { answer(callState.callId) },
                onDecline = { CallManager.declinePending(callState.callId) },
            )
        }
    }
}

/** Android 14+ peut refuser l'affichage des appels en plein écran : on le propose une seule fois. */
@Composable
private fun FullScreenCallPrompt() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("calls", Context.MODE_PRIVATE) }
    var show by remember {
        mutableStateOf(
            !prefs.getBoolean("fullScreenAsked", false) &&
                !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        )
    }
    if (!show) return
    fun close() {
        prefs.edit().putBoolean("fullScreenAsked", true).apply()
        show = false
    }
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Messages en plein écran") },
        text = { Text("Autorise Murmure à s'afficher en grand quand on te parle, même téléphone verrouillé.") },
        confirmButton = {
            TextButton(onClick = {
                close()
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            }) { Text("Autoriser") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Plus tard") } }
    )
}

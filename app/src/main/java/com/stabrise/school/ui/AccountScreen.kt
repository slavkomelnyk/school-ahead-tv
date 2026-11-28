@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stabrise.school.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Card
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.stabrise.school.data.Auth
import com.stabrise.school.data.DeviceCodeBody
import com.stabrise.school.data.DeviceLogin
import com.stabrise.school.data.NetworkModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import retrofit2.HttpException

/** The profiles of this TV; with none yet, or to add one, the QR code. */
@Composable
fun AccountScreen() {
    var adding by remember { mutableStateOf(false) }
    val showCode = adding || Auth.accounts.isEmpty()
    BackHandler(enabled = adding) { adding = false }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        if (showCode) SignIn(onSignedIn = { adding = false }) else Profiles(onAdd = { adding = true })
    }
}

@Composable
private fun Profiles(onAdd: () -> Unit) {
    val focused = remember { mutableStateOf(false) }
    val current = Auth.email

    Text(text = "Profiles", style = MaterialTheme.typography.headlineMedium)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        items(Auth.accounts, key = { it.email }) { account ->
            ProfileCard(
                symbol = account.displayName.take(1).uppercase(),
                title = account.displayName,
                detail = if (account.email == current) "✓ In use" else account.maskedEmail,
                onClick = { Auth.switchTo(account.email) },
                modifier = Modifier.firstFocus(account.email == current, focused)
            )
        }
        item {
            ProfileCard(symbol = "+", title = "Add account", detail = "With a QR code", onClick = onAdd)
        }
    }
    Auth.account(current)?.let { account ->
        // A new button for each profile, so a second press does not sign the next one out.
        key(account.email) {
            Button(
                onClick = {
                    Auth.signOut()
                    focused.value = false
                }
            ) {
                Text("Sign out ${account.displayName}")
            }
        }
    }
}

@Composable
private fun ProfileCard(
    symbol: String,
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(onClick = onClick, modifier = modifier.width(180.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(symbol, style = MaterialTheme.typography.displaySmall)
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SignIn(onSignedIn: () -> Unit) {
    // A new number asks the server for a new code.
    var attempt by remember { mutableIntStateOf(0) }
    var login by remember { mutableStateOf<DeviceLogin?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }

    // Leaving the screen cancels this, and with it the polling.
    LaunchedEffect(attempt) {
        login = null
        error = null
        try {
            val started = NetworkModule.auth.createDeviceLogin()
            login = started
            while (true) {
                delay(started.interval * 1000L)
                try {
                    val token = NetworkModule.auth.redeemDeviceLogin(DeviceCodeBody(started.deviceCode))
                    if (token.status == "approved") {
                        Auth.signIn(token.email!!, token.accessToken!!, token.refreshToken!!)
                        onSignedIn()
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.code() == 410) {
                        error = "The code has expired"
                        break
                    }
                } catch (e: java.io.IOException) {
                    // A dropped connection: keep asking.
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Could not start sign-in. Check the connection."
        }
    }

    LaunchedEffect(error) {
        // Keeps the focus on this screen, and moves it to the button when there is one.
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }

    Text(text = "Sign in with your phone", style = MaterialTheme.typography.headlineMedium)
    val current = login
    val message = error
    when {
        message != null -> Text(text = message, style = MaterialTheme.typography.bodyLarge)
        current == null -> Text(text = "Loading...", style = MaterialTheme.typography.bodyLarge)
        else -> {
            Text(
                text = "Scan the code with a phone or tablet signed in to the account you want here",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            val qr = remember(current.verificationUrl) { qrCode(current.verificationUrl).asImageBitmap() }
            Image(
                bitmap = qr,
                contentDescription = "QR code to sign in",
                // Sharp squares when scaled up.
                filterQuality = FilterQuality.None,
                modifier = Modifier.size(220.dp)
            )
            Text(
                text = current.userCode.chunked(4).joinToString("-"),
                style = MaterialTheme.typography.headlineSmall
            )
            // Only where to go: the code is typed there, not part of the address.
            Text(
                text = "or open ${current.verificationUrl.substringBefore('#')} and enter the code",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "This TV will only be able to show lessons",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    Button(onClick = { attempt++ }, modifier = Modifier.focusRequester(focus)) {
        Text("New code")
    }
}

/** Black on white, one pixel per module, with the quiet zone scanners need. */
private fun qrCode(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix.get(i % matrix.width, i / matrix.width)) android.graphics.Color.BLACK
        else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

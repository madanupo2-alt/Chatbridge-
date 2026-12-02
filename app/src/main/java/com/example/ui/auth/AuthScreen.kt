package com.example.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BartaTheme
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PhoneAuthStep {
    PHONE_INPUT,
    OTP_VERIFICATION,
}

@Composable
fun AuthScreen(
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var step by rememberSaveable { mutableStateOf(PhoneAuthStep.PHONE_INPUT) }
    var selectedCountry by remember { mutableStateOf(DEFAULT_BANGLADESH_COUNTRY) }
    var showCountryPicker by remember { mutableStateOf(false) }

    var phoneInput by rememberSaveable { mutableStateOf("") }
    var sentE164Phone by rememberSaveable { mutableStateOf("") }
    var verificationId by rememberSaveable { mutableStateOf("") }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }

    var otpCode by rememberSaveable { mutableStateOf("") }
    var resendSecondsRemaining by rememberSaveable { mutableIntStateOf(0) }
    var otpSessionCounter by rememberSaveable { mutableIntStateOf(0) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // 60-second resend countdown while on OTP verification step
    LaunchedEffect(step, otpSessionCounter) {
        if (step == PhoneAuthStep.OTP_VERIFICATION && resendSecondsRemaining > 0) {
            while (resendSecondsRemaining > 0) {
                delay(1_000L)
                resendSecondsRemaining -= 1
            }
        }
    }

    if (step == PhoneAuthStep.OTP_VERIFICATION) {
        BackHandler {
            if (!isLoading) {
                step = PhoneAuthStep.PHONE_INPUT
                otpCode = ""
                errorMessage = null
            }
        }
    }

    val sendOtp: (isResend: Boolean) -> Unit = { isResend ->
        val targetPhone = if (isResend && sentE164Phone.isNotBlank()) {
            sentE164Phone
        } else {
            formatE164PhoneNumber(selectedCountry, phoneInput).orEmpty()
        }

        if (targetPhone.isBlank()) {
            errorMessage = "Please enter a valid mobile number for ${selectedCountry.name} (${selectedCountry.dialCode})."
        } else {
            keyboardController?.hide()
            errorMessage = null
            isLoading = true
            sendPhoneVerificationCode(
                context = context,
                e164PhoneNumber = targetPhone,
                resendToken = if (isResend) resendToken else null,
                scope = scope,
                onCodeSent = { vId, token ->
                    isLoading = false
                    sentE164Phone = targetPhone
                    verificationId = vId
                    resendToken = token
                    otpCode = ""
                    resendSecondsRemaining = 60
                    otpSessionCounter += 1
                    step = PhoneAuthStep.OTP_VERIFICATION
                },
                onVerificationSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onVerificationError = { msg ->
                    isLoading = false
                    errorMessage = msg
                },
            )
        }
    }

    val submitOtp: () -> Unit = {
        keyboardController?.hide()
        errorMessage = null
        isLoading = true
        scope.launch {
            verifyOtpCode(
                verificationId = verificationId,
                otpCode = otpCode,
                onSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onError = { msg ->
                    isLoading = false
                    errorMessage = msg
                },
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        BartaTheme.colors.headerContainer.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step == PhoneAuthStep.OTP_VERIFICATION) {
                IconButton(
                    onClick = {
                        if (!isLoading) {
                            step = PhoneAuthStep.PHONE_INPUT
                            otpCode = ""
                            errorMessage = null
                        }
                    },
                    modifier = Modifier.testTag("otp_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Edit phone number",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }

            IconButton(
                onClick = onToggleDarkMode,
                modifier = Modifier.testTag("auth_dark_mode_toggle"),
            ) {
                Icon(
                    imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (isDarkMode) "Switch to light mode" else "Switch to dark mode",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // App brand pill
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubble,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "phoneAuthStep",
            ) { currentStep ->
                when (currentStep) {
                    PhoneAuthStep.PHONE_INPUT -> {
                        PhoneInputContent(
                            selectedCountry = selectedCountry,
                            phoneInput = phoneInput,
                            isLoading = isLoading,
                            errorMessage = errorMessage,
                            onOpenCountryPicker = { showCountryPicker = true },
                            onPhoneChange = { input ->
                                phoneInput = input.filter { it.isDigit() || it == ' ' || it == '-' || it == '+' }
                                    .take(18)
                                errorMessage = null
                            },
                            onClearPhone = {
                                phoneInput = ""
                                errorMessage = null
                            },
                            onSendOtp = { sendOtp(false) },
                        )
                    }

                    PhoneAuthStep.OTP_VERIFICATION -> {
                        OtpVerificationContent(
                            sentE164Phone = sentE164Phone,
                            otpCode = otpCode,
                            resendSecondsRemaining = resendSecondsRemaining,
                            isLoading = isLoading,
                            errorMessage = errorMessage,
                            onOtpChange = { updated ->
                                val digits = updated.filter { it.isDigit() }.take(6)
                                otpCode = digits
                                errorMessage = null
                                if (digits.length == 6 && !isLoading) {
                                    submitOtp()
                                }
                            },
                            onVerifyOtp = submitOtp,
                            onResendOtp = { sendOtp(true) },
                            onEditPhoneNumber = {
                                if (!isLoading) {
                                    step = PhoneAuthStep.PHONE_INPUT
                                    otpCode = ""
                                    errorMessage = null
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showCountryPicker) {
        CountryCodePickerSheet(
            selectedCountry = selectedCountry,
            onSelectCountry = { country ->
                selectedCountry = country
                errorMessage = null
            },
            onDismiss = { showCountryPicker = false },
        )
    }
}

@Composable
private fun PhoneInputContent(
    selectedCountry: CountryCode,
    phoneInput: String,
    isLoading: Boolean,
    errorMessage: String?,
    onOpenCountryPicker: () -> Unit,
    onPhoneChange: (String) -> Unit,
    onClearPhone: () -> Unit,
    onSendOtp: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_login_hero),
                contentDescription = "Barta Chat messaging illustration",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(22.dp)),
                contentScale = ContentScale.Crop,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.sign_in_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.sign_in_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Country picker selector
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(14.dp),
                )
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !isLoading, onClick = onOpenCountryPicker)
                .testTag("country_code_picker_button"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = selectedCountry.flag,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Column {
                        Text(
                            text = selectedCountry.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Country code ${selectedCountry.dialCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Choose country code",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = phoneInput,
            onValueChange = onPhoneChange,
            label = { Text("Phone Number") },
            placeholder = { Text(selectedCountry.exampleHint) },
            prefix = {
                Text(
                    text = "${selectedCountry.dialCode} ",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            trailingIcon = {
                if (phoneInput.isNotEmpty() && !isLoading) {
                    IconButton(onClick = onClearPhone) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear number")
                    }
                }
            },
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { onSendOtp() }),
            shape = RoundedCornerShape(14.dp),
            supportingText = {
                val preview = formatE164PhoneNumber(selectedCountry, phoneInput)
                if (preview != null) {
                    Text("SMS will be sent to $preview")
                } else {
                    Text("Example for ${selectedCountry.name}: ${selectedCountry.dialCode} ${selectedCountry.exampleHint}")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_number_input"),
        )

        ErrorBanner(errorMessage = errorMessage, testTag = "phone_error_banner")

        Button(
            onClick = onSendOtp,
            enabled = !isLoading && phoneInput.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("send_otp_button"),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.5.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text("Sending SMS OTP…")
            } else {
                Text(
                    text = stringResource(R.string.send_otp_button),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun OtpVerificationContent(
    sentE164Phone: String,
    otpCode: String,
    resendSecondsRemaining: Int,
    isLoading: Boolean,
    errorMessage: String?,
    onOtpChange: (String) -> Unit,
    onVerifyOtp: () -> Unit,
    onResendOtp: () -> Unit,
    onEditPhoneNumber: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.otp_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Enter the 6-digit verification code sent via SMS to $sentE164Phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // 6-digit visual OTP digit boxes backed by BasicTextField
        OtpSixDigitField(
            otpCode = otpCode,
            enabled = !isLoading,
            isError = errorMessage != null,
            onOtpChange = onOtpChange,
            onDone = onVerifyOtp,
        )

        ErrorBanner(errorMessage = errorMessage, testTag = "otp_error_banner")

        Button(
            onClick = onVerifyOtp,
            enabled = !isLoading && otpCode.length == 6,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("verify_otp_button"),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.5.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text("Verifying OTP…")
            } else {
                Text(
                    text = stringResource(R.string.verify_otp_button),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        OutlinedButton(
            onClick = onResendOtp,
            enabled = !isLoading && resendSecondsRemaining <= 0,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("resend_otp_button"),
        ) {
            if (resendSecondsRemaining > 0) {
                Text("Resend OTP in ${resendSecondsRemaining}s")
            } else {
                Text("Resend OTP")
            }
        }

        TextButton(
            onClick = onEditPhoneNumber,
            enabled = !isLoading,
            modifier = Modifier.testTag("edit_phone_number_button"),
        ) {
            Text("Wrong number? Change phone number")
        }
    }
}

@Composable
private fun OtpSixDigitField(
    otpCode: String,
    enabled: Boolean,
    isError: Boolean,
    onOtpChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    BasicTextField(
        value = otpCode,
        onValueChange = onOtpChange,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 1.sp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("otp_code_input"),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(6) { index ->
                    val char = otpCode.getOrNull(index)?.toString() ?: ""
                    val isFocusedSlot = index == otpCode.length || (otpCode.length == 6 && index == 5)
                    val borderColor = when {
                        isError -> MaterialTheme.colorScheme.error
                        isFocusedSlot -> MaterialTheme.colorScheme.primary
                        char.isNotEmpty() -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    val bgColor = if (char.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgColor)
                            .border(
                                width = if (isFocusedSlot || isError) 2.dp else 1.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = char,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun ErrorBanner(
    errorMessage: String?,
    testTag: String,
) {
    if (errorMessage != null) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

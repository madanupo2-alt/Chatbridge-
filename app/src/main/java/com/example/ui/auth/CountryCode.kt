package com.example.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BartaTheme

data class CountryCode(
    val name: String,
    val iso: String,
    val dialCode: String,
    val flag: String,
    val exampleHint: String,
)

val DEFAULT_BANGLADESH_COUNTRY = CountryCode(
    name = "Bangladesh",
    iso = "BD",
    dialCode = "+880",
    flag = "\uD83C\uDDE7\uD83C\uDDE9",
    exampleHint = "1712-345678",
)

val SUPPORTED_COUNTRY_CODES: List<CountryCode> = listOf(
    DEFAULT_BANGLADESH_COUNTRY,
    CountryCode("India", "IN", "+91", "\uD83C\uDDEE\uD83C\uDDF3", "9876543210"),
    CountryCode("Pakistan", "PK", "+92", "\uD83C\uDDF5\uD83C\uDDF0", "3001234567"),
    CountryCode("United States", "US", "+1", "\uD83C\uDDFA\uD83C\uDDF8", "2015550123"),
    CountryCode("Canada", "CA", "+1", "\uD83C\uDDE8\uD83C\uDDE6", "4165550199"),
    CountryCode("United Kingdom", "GB", "+44", "\uD83C\uDDEC\uD83C\uDDE7", "7911123456"),
    CountryCode("Saudi Arabia", "SA", "+966", "\uD83C\uDDF8\uD83C\uDDE6", "501234567"),
    CountryCode("United Arab Emirates", "AE", "+971", "\uD83C\uDDE6\uD83C\uDDEA", "501234567"),
    CountryCode("Qatar", "QA", "+974", "\uD83C\uDDF6\uD83C\uDDE6", "33123456"),
    CountryCode("Kuwait", "KW", "+965", "\uD83C\uDDF0\uD83C\uDDFC", "50012345"),
    CountryCode("Oman", "OM", "+968", "\uD83C\uDDF4\uD83C\uDDF2", "92123456"),
    CountryCode("Malaysia", "MY", "+60", "\uD83C\uDDF2\uD83C\uDDFE", "123456789"),
    CountryCode("Singapore", "SG", "+65", "\uD83C\uDDF8\uD83C\uDDEC", "81234567"),
    CountryCode("Australia", "AU", "+61", "\uD83C\uDDE6\uD83C\uDDFA", "412345678"),
    CountryCode("Germany", "DE", "+49", "\uD83C\uDDE9\uD83C\uDDEA", "15123456789"),
    CountryCode("France", "FR", "+33", "\uD83C\uDDEB\uD83C\uDDF7", "612345678"),
    CountryCode("Italy", "IT", "+39", "\uD83C\uDDEE\uD83C\uDDF9", "3123456789"),
    CountryCode("Japan", "JP", "+81", "\uD83C\uDDEF\uD83C\uDDF5", "9012345678"),
    CountryCode("South Korea", "KR", "+82", "\uD83C\uDDF0\uD83C\uDDF7", "1012345678"),
    CountryCode("Indonesia", "ID", "+62", "\uD83C\uDDEE\uD83C\uDDE9", "8123456789"),
    CountryCode("Thailand", "TH", "+66", "\uD83C\uDDF9\uD83C\uDDED", "812345678"),
    CountryCode("Nepal", "NP", "+977", "\uD83C\uDDF3\uD83C\uDDF5", "9841234567"),
    CountryCode("Sri Lanka", "LK", "+94", "\uD83C\uDDF1\uD83C\uDDF0", "712345678"),
    CountryCode("Turkey", "TR", "+90", "\uD83C\uDDF9\uD83C\uDDF7", "5012345678"),
)

/**
 * Formats a user-entered local phone number with the selected country dial code into E.164 format.
 * Automatically trims spaces, punctuation, and trunk prefix '0' (e.g., BD 01712345678 -> +8801712345678).
 */
fun formatE164PhoneNumber(country: CountryCode, rawInput: String): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    val digitsOnly = trimmed.filter { it.isDigit() }
    if (digitsOnly.isEmpty()) return null

    // If user pasted the dial code without '+' or with '+', normalize local digits cleanly
    val dialDigits = country.dialCode.removePrefix("+")
    val localDigits = when {
        trimmed.startsWith("+") && digitsOnly.startsWith(dialDigits) -> {
            digitsOnly.removePrefix(dialDigits).trimStart('0')
        }
        digitsOnly.startsWith(dialDigits) && digitsOnly.length >= dialDigits.length + 8 -> {
            digitsOnly.removePrefix(dialDigits).trimStart('0')
        }
        digitsOnly.startsWith("0") -> digitsOnly.trimStart('0')
        else -> digitsOnly
    }

    val fullDigits = "$dialDigits$localDigits"
    if (localDigits.length < 6 || fullDigits.length !in 7..15) {
        return null
    }
    return "+$fullDigits"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryCodePickerSheet(
    selectedCountry: CountryCode,
    onSelectCountry: (CountryCode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }

    val filtered = remember(search) {
        val q = search.trim()
        if (q.isEmpty()) {
            SUPPORTED_COUNTRY_CODES
        } else {
            SUPPORTED_COUNTRY_CODES.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.dialCode.contains(q, ignoreCase = true) ||
                    it.iso.contains(q, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Select Country",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search country or dial code (+880)…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("country_search_input"),
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(filtered, key = { "${it.iso}_${it.dialCode}" }) { country ->
                    val isSelected = country.iso == selectedCountry.iso && country.dialCode == selectedCountry.dialCode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCountry(country)
                                onDismiss()
                            }
                            .padding(vertical = 14.dp, horizontal = 8.dp)
                            .testTag("country_item_${country.iso}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = country.flag,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Column {
                                Text(
                                    text = country.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                Text(
                                    text = country.dialCode,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    HorizontalDivider(color = BartaTheme.colors.divider)
                }
            }
        }
    }
}

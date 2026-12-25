package com.naofunyan.bookcover.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkThinDivider
import com.naofunyan.bookcover.ui.theme.EinkWhite

@Composable
internal fun SettingsLanguageModal(
    selectedLanguageCode: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val activeCode = AppLocalization.optionForCode(selectedLanguageCode).code

    SettingsModalFrame(
        title = stringResource(R.string.settings_language_title),
        onDismiss = onDismiss,
        maxWidthDp = 420
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppLocalization.languages.forEach { lang ->
                val isSelected = lang.code.equals(activeCode, ignoreCase = true)
                val langName = lang.nameRes?.let { stringResource(it) } ?: lang.fallbackName
                val nativeLabel = lang.nativeLabelRes?.let { stringResource(it) } ?: lang.fallbackNativeLabel
                BrutalistShadowBox(
                    modifier = Modifier.fillMaxWidth(),
                    shadowOffset = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(2.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                            .clickable { onSelectLanguage(lang.code) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = langName,
                                color = EinkBlack,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Title
                            )
                            Text(
                                text = nativeLabel,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.BodySecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .background(EinkBlack, RectangleShape)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_selected),
                                    color = EinkWhite,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .background(EinkWhite, RectangleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
internal fun SettingsFaqModal(
    onDismiss: () -> Unit
) {
    SettingsModalFrame(
        title = stringResource(R.string.settings_doc_faq),
        subtitle = stringResource(R.string.faq_modal_subtitle),
        onDismiss = onDismiss,
        maxWidthDp = 480
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            InfoFaqBlock(
                question = stringResource(R.string.faq_q1),
                answer = stringResource(R.string.faq_a1)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q5),
                answer = stringResource(R.string.faq_a5)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q2),
                answer = stringResource(R.string.faq_a2)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q3),
                answer = stringResource(R.string.faq_a3)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q4),
                answer = stringResource(R.string.faq_a4)
            )
        }
    }
}

@Composable
internal fun SettingsFeedbackModal(
    state: BookCoverUiState,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val resolvedLocale = FeedbackLinks.resolveLocaleKey(state.selectedLanguageCode)
    val googleFormUrl = FeedbackLinks.resolveGoogleFormUrl(state.selectedLanguageCode)
    val diagnosticsText = remember(state.profile, state.selectedLanguageCode) {
        FeedbackLinks.buildClipboardDiagnosticsText(context, state.profile)
    }
    val clipboardLabel = stringResource(R.string.feedback_clipboard_label)
    val copiedForFormMsg = stringResource(R.string.feedback_toast_copied_for_form)
    val copiedClipboardMsg = stringResource(R.string.feedback_toast_copied_clipboard)
    val formMissingMsg = stringResource(R.string.feedback_toast_form_missing, resolvedLocale)

    fun copyDiagnosticsToClipboard(toastMessage: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(clipboardLabel, diagnosticsText))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    SettingsModalFrame(
        title = stringResource(R.string.settings_doc_feedback),
        onDismiss = onDismiss,
        maxWidthDp = 460
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Unified Google Form section (Open button + Copyable Device Info)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .background(EinkWhite)
                        .clickable {
                            if (googleFormUrl != null) {
                                copyDiagnosticsToClipboard(copiedForFormMsg)
                                onDismiss()
                                onOpenUrl(googleFormUrl)
                            } else {
                                Toast.makeText(
                                    context,
                                    formMissingMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.feedback_google_form),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Control
                    )
                    SettingsActionLabel(
                        text = stringResource(R.string.common_open),
                        color = EinkBlack,
                        trailingIconRes = R.drawable.ic_open_in_new
                    )
                }

                HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.feedback_device_info_header),
                        color = EinkMutedText,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption
                    )
                    Text(
                        text = diagnosticsText,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Caption,
                        lineHeight = 17.sp
                    )
                    SettingsRowFixedButton(
                        text = stringResource(R.string.common_copy),
                        isInverted = false,
                        fullWidth = true,
                        onClick = {
                            copyDiagnosticsToClipboard(copiedClipboardMsg)
                        }
                    )
                }
            }

            DocGridButton(
                title = stringResource(R.string.feedback_github_issues),
                actionLabel = stringResource(R.string.common_open),
                trailingIconRes = R.drawable.ic_open_in_new,
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildGithubIssueUrl(context, state.profile))
                }
            )
            DocGridButton(
                title = stringResource(R.string.feedback_email),
                actionLabel = stringResource(R.string.common_send),
                trailingIconRes = R.drawable.ic_open_in_new,
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildSupportMailtoUrl(context, state.profile))
                }
            )
        }
    }
}

@Composable
internal fun InfoFaqBlock(
    question: String,
    answer: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = question,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary
        )
        Text(
            text = answer,
            color = EinkMutedText,
            fontSize = BooxTextSizes.BodySecondary,
            lineHeight = 20.sp
        )
    }
}

@Composable
internal fun SettingsOwnerInfoModal(
    initialText: String,
    initialPosition: OwnerInfoPosition,
    onSave: (text: String, position: OwnerInfoPosition) -> Unit,
    onDismiss: () -> Unit
) {
    var draftText by remember(initialText) { mutableStateOf(initialText) }
    var draftPosition by remember(initialPosition) { mutableStateOf(initialPosition) }
    val sanitizedDraft = SyncPreferences.sanitizeOwnerInfoText(draftText)
    val hasDraftText = sanitizedDraft.isNotEmpty()

    SettingsModalFrame(
        title = stringResource(R.string.settings_owner_info_title),
        subtitle = stringResource(R.string.settings_owner_info_modal_subtitle),
        onDismiss = onDismiss,
        maxWidthDp = 440,
        modalTestTag = UiTestTags.SETTINGS_OWNER_INFO_MODAL,
        footerContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initialText.isNotEmpty() || draftText.isNotEmpty()) {
                    SettingsRowFixedButton(
                        text = stringResource(R.string.settings_owner_info_btn_clear),
                        isInverted = false,
                        minWidth = 96.dp,
                        onClick = {
                            onSave("", draftPosition)
                            onDismiss()
                        },
                        modifier = Modifier.testTag(UiTestTags.SETTINGS_OWNER_INFO_CLEAR_BTN)
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                if (hasDraftText) {
                    SettingsRowFixedButton(
                        text = stringResource(R.string.settings_owner_info_btn_save),
                        isInverted = true,
                        minWidth = 96.dp,
                        onClick = {
                            onSave(sanitizedDraft, draftPosition)
                            onDismiss()
                        },
                        modifier = Modifier.testTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN)
                    )
                } else {
                    SettingsRowFixedButton(
                        text = stringResource(R.string.common_close),
                        isInverted = false,
                        minWidth = 96.dp,
                        onClick = onDismiss,
                        modifier = Modifier.testTag(UiTestTags.SETTINGS_MODAL_DONE)
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_owner_info_input_label),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_owner_info_char_count,
                            draftText.length,
                            SyncPreferences.MAX_OWNER_INFO_LENGTH
                        ),
                        color = EinkMutedText,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = BooxTextSizes.Caption
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkWhite)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (draftText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_owner_info_input_placeholder),
                                color = EinkMutedText,
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.Body,
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = draftText,
                            onValueChange = { raw ->
                                draftText = raw
                                    .replace(Regex("[\\r\\n\\t]+"), " ")
                                    .take(SyncPreferences.MAX_OWNER_INFO_LENGTH)
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body
                            ),
                            cursorBrush = SolidColor(EinkBlack),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.SETTINGS_OWNER_INFO_INPUT)
                        )
                    }
                    if (draftText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clickable(role = Role.Button) { draftText = "" }
                                .testTag(UiTestTags.SETTINGS_OWNER_INFO_CLEAR_TEXT),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = stringResource(R.string.settings_owner_info_btn_clear),
                                tint = EinkBlack,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_owner_info_position_label),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.5.sp
                )
                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    BrutalistSegmentItem(
                        text = stringResource(OwnerInfoPosition.BOTTOM.displayNameRes),
                        isSelected = draftPosition == OwnerInfoPosition.BOTTOM,
                        onClick = { draftPosition = OwnerInfoPosition.BOTTOM },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.SETTINGS_OWNER_INFO_POS_BOTTOM)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = stringResource(OwnerInfoPosition.TOP.displayNameRes),
                        isSelected = draftPosition == OwnerInfoPosition.TOP,
                        onClick = { draftPosition = OwnerInfoPosition.TOP },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.SETTINGS_OWNER_INFO_POS_TOP)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsModalFrame(
    title: String,
    subtitle: String = "",
    onDismiss: () -> Unit,
    maxWidthDp: Int,
    modalTestTag: String? = null,
    footerContent: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_MODAL_FRAME)
            .fillMaxSize()
            .imePadding()
            .background(EinkBlack.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .then(if (modalTestTag != null) Modifier.testTag(modalTestTag) else Modifier)
                .widthIn(max = maxWidthDp.dp)
                .fillMaxWidth()
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.SectionHeader,
                        letterSpacing = 0.8.sp
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = EinkMutedText,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = BooxTextSizes.Caption
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                BrutalistCloseButton(onClick = onDismiss)
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            content()

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = if (footerContent == null) Arrangement.End else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (footerContent != null) {
                    footerContent()
                } else {
                    BrutalistActionButton(
                        text = stringResource(R.string.common_done),
                        onClick = onDismiss,
                        modifier = Modifier.testTag(UiTestTags.SETTINGS_MODAL_DONE)
                    )
                }
            }
        }
    }
}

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkSurfaceTint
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
                        showArrow = true
                    )
                }

                HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkSurfaceTint)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.feedback_device_info_header),
                            color = EinkMutedText,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Caption,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .border(1.5.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                                .clickable {
                                    copyDiagnosticsToClipboard(copiedClipboardMsg)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.common_copy),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Caption
                            )
                        }
                    }
                    Text(
                        text = diagnosticsText,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Caption,
                        lineHeight = 17.sp
                    )
                }
            }

            DocGridButton(
                title = stringResource(R.string.feedback_github_issues),
                actionLabel = stringResource(R.string.common_open),
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildGithubIssueUrl(context, state.profile))
                }
            )
            DocGridButton(
                title = stringResource(R.string.feedback_email),
                actionLabel = stringResource(R.string.common_send),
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
private fun SettingsModalFrame(
    title: String,
    subtitle: String = "",
    onDismiss: () -> Unit,
    maxWidthDp: Int,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_MODAL_FRAME)
            .fillMaxSize()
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
                    .background(EinkSurfaceTint)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrutalistActionButton(
                    text = stringResource(R.string.common_done),
                    onClick = onDismiss,
                    modifier = Modifier.testTag(UiTestTags.SETTINGS_MODAL_DONE)
                )
            }
        }
    }
}

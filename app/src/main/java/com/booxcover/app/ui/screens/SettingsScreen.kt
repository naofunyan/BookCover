package com.booxcover.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.BuildConfig
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistActionButton
import com.booxcover.app.ui.theme.BrutalistSectionCard
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite
import java.util.Locale

@Composable
fun SettingsScreen(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(EinkWhite)
            .verticalScroll(scrollState),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideLayout = maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
        // Page Header Title
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "SETTINGS & PREFERENCES",
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = (-0.3).sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        }

        // Section 1: Automation & Shortcuts
        BrutalistSectionCard(
            title = "AUTOMATION & SHORTCUTS",
            iconRes = R.drawable.ic_bolt
        ) {
            // Background Auto-Sync Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BACKGROUND AUTO-SYNC",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.isAutoSyncSupported) {
                            "Update lockscreen automatically when NeoReader opens or closes a new book."
                        } else {
                            "Excluded from the Google Play flavor. Use the Control Center Quick Tile below for 1-tap sync."
                        },
                        color = EinkBlack,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }

                if (state.isAutoSyncSupported) {
                    BrutalistActionButton(
                        text = if (state.isAutoSyncEnabled) "[ ON ]" else "[ OFF ]",
                        isInverted = state.isAutoSyncEnabled,
                        onClick = { callbacks.onToggleAutoSync(!state.isAutoSyncEnabled) }
                    )
                } else {
                    BrutalistActionButton(
                        text = "TILE",
                        isInverted = false,
                        onClick = callbacks.onAddQuickTile
                    )
                }
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // NaviBall 1-Tap Sync Shortcut Row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "NAVIBALL 1-TAP SYNC",
                            color = EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (state.isNaviBallSyncEnabled) {
                                "Active · Assign \"BooxCover\" via Boox NaviBall -> Open App for 1-tap silent sync (App Drawer still opens BooxCover normally)"
                            } else {
                                "Make tapping NaviBall -> BooxCover run a silent 1-tap sync while the App Drawer opens BooxCover normally"
                            },
                            color = EinkBlack,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    BrutalistActionButton(
                        text = if (state.isNaviBallSyncEnabled) "ON" else "OFF",
                        isInverted = state.isNaviBallSyncEnabled,
                        onClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) }
                    )
                }

                if (state.isNaviBallSyncEnabled) {
                    BrutalistActionButton(
                        text = "OPEN NAVIBALL SETTINGS",
                        trailingIconRes = R.drawable.ic_arrow_forward,
                        isInverted = false,
                        onClick = callbacks.onOpenNaviBallSettings,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Control Center Tile Row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column {
                    Text(
                        text = "CONTROL CENTER TILE",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Add \"Sync Cover\" quick tile directly to the Onyx Boox top pull-down system shade.",
                        color = EinkBlack,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                BrutalistActionButton(
                    text = "[+ ADD TILE]",
                    isInverted = false,
                    onClick = callbacks.onAddQuickTile,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Section 2: Boox System Integration
        val screensaverRelativePath = "Pictures/cover.png"
        BrutalistSectionCard(
            title = "BOOX SYSTEM INTEGRATION",
            iconRes = R.drawable.ic_terminal
        ) {
            // Native Screensaver Preferences
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = callbacks.onOpenBooxScreensaverSettings)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NATIVE SCREENSAVER PREFERENCES",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Select $screensaverRelativePath as standby image, lock-timeout & rotation",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                BrutalistActionButton(
                    text = "OPEN",
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    isInverted = true,
                    onClick = callbacks.onOpenBooxScreensaverSettings
                )
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Battery Optimization Whitelist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = callbacks.onOpenBatteryWhitelist)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BATTERY OPTIMIZATION WHITELIST",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val statusLabel = if (state.isBatteryOptimizedWhitelisted) {
                        "Status: UNRESTRICTED (Exempt)"
                    } else {
                        "Status: OPTIMIZED (May be frozen by Boox)"
                    }
                    Text(
                        text = "Prevent Boox background freezer from suspending cover syncing · $statusLabel",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                BrutalistActionButton(
                    text = "CHECK",
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    isInverted = true,
                    onClick = callbacks.onOpenBatteryWhitelist
                )
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Boox App Freeze (App Management -> App Freeze)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = callbacks.onOpenBooxAppManagement)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BOOX APP FREEZE",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Open App Management -> App Freeze and exclude BooxCover from Boox background freeze",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                BrutalistActionButton(
                    text = "OPEN",
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    isInverted = false,
                    onClick = callbacks.onOpenBooxAppManagement
                )
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Reopen Onboarding / First-Time Setup Guide
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = callbacks.onOpenOnboarding)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FIRST-TIME SETUP GUIDE",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Review $screensaverRelativePath creation & Boox Screensaver picker instructions",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                BrutalistActionButton(
                    text = "OPEN",
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    isInverted = false,
                    onClick = callbacks.onOpenOnboarding
                )
            }

            if (state.storageFlavor == "play") {
                HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = callbacks.onRequestStoragePermission)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "BOOK LIBRARY FOLDER (SAF)",
                            color = EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.permissionSummary,
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    BrutalistActionButton(
                        text = "PICK",
                        trailingIconRes = R.drawable.ic_arrow_forward,
                        isInverted = false,
                        onClick = callbacks.onRequestStoragePermission
                    )
                }
            }
        }

        // Section 3: Device Info & Silent Developer Gesture
        BrutalistSectionCard(
            title = "DEVICE INFO",
            iconRes = R.drawable.ic_developer_board
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val manufacturerLabel = state.profile.manufacturer.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
                val hardwareValue = "$manufacturerLabel ${state.profile.model}".trim()
                val hardwareSub = "${state.profile.formFactorLabel} · Android ${state.profile.androidRelease} (API ${state.profile.sdkInt})"
                val canvasValue = "${state.profile.panelWidth} × ${state.profile.panelHeight} px"
                val canvasSub = "Aspect ${state.profile.aspectRatio} · ${state.profile.device}"
                val readerStatus = when (state.bookResult) {
                    is BookQueryResult.Success -> "[ACTIVE BOOK LOADED]"
                    is BookQueryResult.EmptyLibrary -> "[READY · NO BOOK OPEN]"
                    is BookQueryResult.Error -> "[QUERY ERROR]"
                    null -> "[CHECKING...]"
                }

                // Spec Grid: 3-column horizontal on tablets/landscape, vertical stack on phones
                if (isWideLayout) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .border(2.dp, EinkBlack, RectangleShape)
                    ) {
                        DeviceSpecCell(
                            label = "HARDWARE TARGET",
                            value = hardwareValue,
                            subValue = hardwareSub,
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(
                            thickness = 1.dp,
                            color = EinkBlack,
                            modifier = Modifier.fillMaxHeight()
                        )
                        DeviceSpecCell(
                            label = "DISPLAY CANVAS",
                            value = canvasValue,
                            subValue = canvasSub,
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(
                            thickness = 1.dp,
                            color = EinkBlack,
                            modifier = Modifier.fillMaxHeight()
                        )
                        DeviceSpecCell(
                            label = "READER PIPELINE",
                            value = "com.onyx.kreader",
                            subValue = readerStatus,
                            subValueBold = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(2.dp, EinkBlack, RectangleShape)
                    ) {
                        DeviceSpecCell(
                            label = "HARDWARE TARGET",
                            value = hardwareValue,
                            subValue = hardwareSub
                        )
                        HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                        DeviceSpecCell(
                            label = "DISPLAY CANVAS",
                            value = canvasValue,
                            subValue = canvasSub
                        )
                        HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                        DeviceSpecCell(
                            label = "READER PIPELINE",
                            value = "com.onyx.kreader",
                            subValue = readerStatus,
                            subValueBold = true
                        )
                    }
                }

                // Version & Flavor Box (5-tap hidden gesture opens Legacy UI & Diagnostics)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkWhite)
                        .clickable(onClick = callbacks.onVersionBadgeTap)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_verified),
                        contentDescription = null,
                        tint = EinkBlack,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "BOOXCOVER V${BuildConfig.VERSION_NAME.uppercase(Locale.US)} (${BuildConfig.FLAVOR_DISTRIBUTION.uppercase(Locale.US)} FLAVOR)",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun DeviceSpecCell(
    label: String,
    value: String,
    subValue: String,
    modifier: Modifier = Modifier,
    subValueBold: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = subValue,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = if (subValueBold) FontWeight.Bold else FontWeight.Normal,
            fontSize = 12.sp
        )
    }
}

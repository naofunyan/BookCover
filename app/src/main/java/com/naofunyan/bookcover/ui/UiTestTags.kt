package com.naofunyan.bookcover.ui

/**
 * Stable semantic testTag constants used by Compose UI behavioral tests and visual snapshot checks.
 */
object UiTestTags {
    // Onboarding
    const val ONBOARDING_LANG_CHIP = "onboarding_lang_chip"
    const val ONBOARDING_LANG_OVERLAY = "onboarding_lang_overlay"
    fun onboardingLangOption(code: String) = "onboarding_lang_option_$code"
    const val ONBOARDING_STEP_ACCESS = "onboarding_step_access"
    const val ONBOARDING_STEP_LINK = "onboarding_step_link"
    const val ONBOARDING_STEP_SYNC = "onboarding_step_sync"
    const val ONBOARDING_GITHUB_PERMISSION_CTA = "onboarding_github_permission_cta"
    const val ONBOARDING_PLAY_FOLDERS_CARD = "onboarding_play_folders_card"
    fun onboardingPlayRemoveFolder(treeDocId: String) = "onboarding_play_remove_folder_$treeDocId"
    const val ONBOARDING_CONFLICT_BANNER = "onboarding_conflict_banner"
    const val ONBOARDING_CLEAR_CONFLICT_CTA = "onboarding_clear_conflict_cta"
    const val ONBOARDING_FREEZE_OPEN_CTA = "onboarding_freeze_open_cta"
    const val ONBOARDING_FREEZE_CONFIRM_CTA = "onboarding_freeze_confirm_cta"
    const val ONBOARDING_FREEZE_OPEN_AGAIN_CTA = "onboarding_freeze_open_again_cta"
    const val ONBOARDING_FREEZE_DONE_BADGE = "onboarding_freeze_done_badge"

    // Cover screen
    const val COVER_LAYOUT_COMPACT = "cover_layout_compact"
    const val COVER_LAYOUT_WIDE = "cover_layout_wide"
    const val COVER_PREVIEW_CANVAS = "cover_preview_canvas"
    const val COVER_LANDSCAPE_SIDE_BY_SIDE = "cover_landscape_side_by_side"
    const val COVER_SYNC_CTA = "cover_sync_cta"
    const val COVER_FIT_MODE = "cover_fit_mode"
    const val COVER_FILL_MODE = "cover_fill_mode"
    const val COVER_STRETCH_MODE = "cover_stretch_mode"
    const val COVER_FRAMED_MODE = "cover_framed_mode"
    const val COVER_ORIENTATION_AUTO = "cover_orientation_auto"
    const val COVER_ORIENTATION_PORTRAIT = "cover_orientation_portrait"
    const val COVER_ORIENTATION_LANDSCAPE = "cover_orientation_landscape"
    const val COVER_ROTATE_RIGHT = "cover_rotate_right"
    const val COVER_FULLSCREEN_TRIGGER = "cover_fullscreen_trigger"
    const val FULLSCREEN_ROTATE_LEFT = "fullscreen_rotate_left"
    const val FULLSCREEN_ROTATE_RIGHT = "fullscreen_rotate_right"
    const val COVER_PROGRESS_FORMAT_PERCENT = "cover_progress_format_percent"
    const val COVER_PROGRESS_FORMAT_PAGE = "cover_progress_format_page"
    const val COVER_PROGRESS_POSITION_TRIGGER = "cover_progress_position_trigger"
    fun coverProgressPositionOption(name: String) = "cover_progress_position_option_$name"

    // Top bar & updates
    const val TOP_BAR_UPDATE_BADGE = "top_bar_update_badge"
    const val SETTINGS_UPDATE_ACTION_BTN = "settings_update_action_btn"
    const val UPDATE_MODAL_FRAME = "update_modal_frame"
    const val UPDATE_MODAL_NOTES = "update_modal_notes"
    const val UPDATE_MODAL_PRIMARY_CTA = "update_modal_primary_cta"
    const val UPDATE_MODAL_GITHUB_CTA = "update_modal_github_cta"

    // Settings screen & modals
    const val SETTINGS_AUTOSYNC_ROW = "settings_autosync_row"
    const val SETTINGS_NAVIBALL_ROW = "settings_naviball_row"
    const val SETTINGS_NAVIBALL_GUIDE = "settings_naviball_guide"
    const val SETTINGS_SIDE_BUTTONS_ROW = "settings_side_buttons_row"
    const val SETTINGS_SIDE_BUTTONS_TRIGGER = "settings_side_buttons_trigger"
    fun settingsSideButtonsOption(name: String) = "settings_side_buttons_option_$name"
    const val SETTINGS_SAF_SECTION = "settings_saf_section"
    const val SETTINGS_LANGUAGE_ROW = "settings_language_row"
    fun settingsUiScaleOption(percent: Int) = "settings_ui_scale_$percent"
    const val SETTINGS_CRASH_REPORTING_ROW = "settings_crash_reporting_row"
    const val SETTINGS_DOC_FAQ = "settings_doc_faq"
    const val SETTINGS_DOC_LICENSES = "settings_doc_licenses"
    const val SETTINGS_DOC_PRIVACY = "settings_doc_privacy"
    const val SETTINGS_DOC_FEEDBACK = "settings_doc_feedback"
    const val SETTINGS_MODAL_FRAME = "settings_modal_frame"
    const val SETTINGS_MODAL_DONE = "settings_modal_done"
    const val SETTINGS_LICENSES_VIEW = "settings_licenses_view"
    const val SETTINGS_PRIVACY_VIEW = "settings_privacy_view"
    const val SETTINGS_SUBSCREEN_BACK = "settings_subscreen_back"
}

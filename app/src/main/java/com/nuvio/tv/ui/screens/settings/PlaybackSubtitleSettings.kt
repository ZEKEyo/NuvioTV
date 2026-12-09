package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.data.local.AVAILABLE_SUBTITLE_LANGUAGES
import com.nuvio.tv.data.local.LibassRenderScale
import com.nuvio.tv.data.local.LibassRenderMode
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.SubtitleLanguageOption
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.data.local.displayName
import com.nuvio.tv.ui.theme.NuvioPrimitives

internal val SubtitleSettingsTextColors = listOf(
    Color.White,
    Color(0xFFD9D9D9),
    Color.Yellow,
    Color.Cyan,
    Color.Green,
    Color.Magenta,
    Color(0xFFFF6B6B),
    Color(0xFFFFA500),
    Color(0xFF90EE90)
)

internal val SubtitleSettingsOutlineColors = listOf(
    Color.Black,
    NuvioPrimitives.neutral900,
    NuvioPrimitives.neutral750,
    Color.White
)

@Composable
internal fun PlaybackSubtitlesSection(
    settings: PlayerSettings,
    onUpdate: PlaybackSettingsUpdate,
    onOpenDialog: (PlaybackDialog) -> Unit
) {
    val style = settings.subtitleStyle
    val enabled = settings.playerPreference != PlayerPreference.EXTERNAL
    val languageSelectionEnabled = enabled || settings.externalPlayerForwardSubtitles

    SettingsSectionLabel(text = stringResource(R.string.sub_languages_label))
    SettingsActionRow(
        title = stringResource(R.string.sub_preferred_lang),
        subtitle = null,
        value = subtitleLanguageLabel(style),
        enabled = languageSelectionEnabled,
        onClick = { onOpenDialog(PlaybackDialog.SUBTITLE_LANGUAGE) }
    )
    SettingsActionRow(
        title = stringResource(R.string.sub_secondary_lang),
        subtitle = null,
        value = style.secondaryPreferredLanguage
            ?.let { code -> AVAILABLE_SUBTITLE_LANGUAGES.find { it.code == code }?.displayName }
            ?: stringResource(R.string.sub_not_set),
        enabled = languageSelectionEnabled,
        onClick = { onOpenDialog(PlaybackDialog.SECONDARY_SUBTITLE_LANGUAGE) }
    )
    autoSyncSettingsItems(enabled = enabled) // AutoSync hook
    audioSyncSettingsItems(enabled = enabled)

    SettingsToggleRow(
        title = stringResource(R.string.sub_use_forced_subtitles),
        subtitle = stringResource(R.string.sub_use_forced_subtitles_desc),
        checked = style.useForcedSubtitles,
        onToggle = { onUpdate { setUseForcedSubtitles(!style.useForcedSubtitles) } },
        enabled = enabled
    )
    SettingsToggleRow(
        title = stringResource(R.string.sub_show_only_preferred_languages),
        subtitle = stringResource(
            if (style.hasPreferredSubtitleLanguage) {
                R.string.sub_show_only_preferred_languages_desc
            } else {
                R.string.sub_show_only_preferred_languages_needs_language
            }
        ),
        checked = style.filtersToPreferredLanguages,
        onToggle = { onUpdate { setSubtitleShowOnlyPreferredLanguages(!style.filtersToPreferredLanguages) } },
        enabled = enabled && style.hasPreferredSubtitleLanguage
    )
    SettingsToggleRow(
        title = stringResource(R.string.sub_strip_sdh),
        subtitle = stringResource(R.string.sub_strip_sdh_desc),
        checked = style.stripSdh,
        onToggle = { onUpdate { setSubtitleStripSdh(!style.stripSdh) } },
        enabled = enabled
    )
    // Settings added by Nuvio Sift
    SettingsSectionLabel(text = "Remove Profanity (Nuvio Sift)")
    SettingsActionRow(
        title = "Use recommended settings (Nuvio Sift)",
        subtitle = "Turns on Remove Profanity, listening to the audio, expected swears and noisy-scene safety; " +
            "listening to everything off; 3 subtitles per addon. Download the speech model under Audio sync too.",
        onClick = {
            onUpdate {
                setCleanSwears(true)
                setCleanSwearsListen(true)
                setCleanSwearsListenAll(false)
                setSiftExpectSwears(true)
                setSiftNoisyWholeLine(true)
                setSiftVerifyMutes(false)
                setSiftHeadStart(false)
                setSubtitlesPerAddon(3)
                setSiftDubtitles(true)
                setSiftDubtitleAutoSwitch(true)
                setSiftPreferDubSources(true)
                setSiftLastUsed(true)
            }
        },
        enabled = enabled
    )
    SettingsToggleRow(
        title = "Remove Profanity (Nuvio Sift)",
        subtitle = "Shows swear words in any subtitle as **** and mutes them in the audio. " +
            "Without the options below, the whole subtitle line is muted. Recommended: on.",
        checked = style.cleanSwears,
        onToggle = { onUpdate { setCleanSwears(!style.cleanSwears) } },
        enabled = enabled
    )
    SettingsToggleRow(
        title = "Listen to the audio (Nuvio Sift)",
        subtitle = "Listens a few seconds ahead on the TV itself and mutes only the swear word, not the whole " +
            "line. Needs the English speech model (Audio sync). Recommended: on. Moderate processing.",
        checked = style.cleanSwearsListen,
        onToggle = { onUpdate { setCleanSwearsListen(!style.cleanSwearsListen) } },
        enabled = enabled && style.cleanSwears
    )
    SettingsToggleRow(
        title = "Listen to everything (Nuvio Sift)",
        subtitle = "Transcribes all dialogue, so it also mutes swears the subtitles leave out and works with " +
            "subtitles off. Heavy: may cause stutter on 2 GB devices. Recommended: off unless needed.",
        checked = style.cleanSwearsListenAll,
        onToggle = { onUpdate { setCleanSwearsListenAll(!style.cleanSwearsListenAll) } },
        enabled = enabled && style.cleanSwears && style.cleanSwearsListen
    )
    SettingsToggleRow(
        title = "Listen for expected swears (Nuvio Sift)",
        subtitle = "Tells the speech model which swear the subtitle says is coming, so shouted or noisy ones are " +
            "caught. Slightly more processing. Recommended: on; turn off if playback struggles. Applies next video.",
        checked = style.siftExpectSwears,
        onToggle = { onUpdate { setSiftExpectSwears(!style.siftExpectSwears) } },
        enabled = enabled && style.cleanSwears && style.cleanSwearsListen
    )
    SettingsToggleRow(
        title = "Play it safe in noisy scenes (Nuvio Sift)",
        subtitle = "When a crowd or loud music hides where the swear is, mutes the whole short line so nothing " +
            "slips through. Off: mutes a best guess, keeping more words but sometimes missing. Recommended: on.",
        checked = style.siftNoisyWholeLine,
        onToggle = { onUpdate { setSiftNoisyWholeLine(!style.siftNoisyWholeLine) } },
        enabled = enabled && style.cleanSwears && style.cleanSwearsListen
    )
    SettingsToggleRow(
        title = "Double-check mutes (Nuvio Sift)",
        subtitle = "Listens again to each muted spot with the mute applied: a swear still heard gets muted, " +
            "a cut-off neighbouring word is kept. Very heavy: doubles speech work; may fall behind in " +
            "swear-heavy films on 2-3 GB devices. Recommended: off. Applies next video.",
        checked = style.siftVerifyMutes,
        onToggle = { onUpdate { setSiftVerifyMutes(!style.siftVerifyMutes) } },
        enabled = enabled && style.cleanSwears && style.cleanSwearsListen
    )
    SettingsToggleRow(
        title = "Give Sift a head start (Nuvio Sift)",
        subtitle = "After you press play, skip or seek, waits up to 8 s before playing so Sift has heard the " +
            "next few lines; swears right after a jump are then caught instead of guessed. Warning: adds that " +
            "wait every time you move around in the video. Recommended: off.",
        checked = style.siftHeadStart,
        onToggle = { onUpdate { setSiftHeadStart(!style.siftHeadStart) } },
        enabled = enabled && style.cleanSwears && style.cleanSwearsListen
    )
    SliderSettingsItem(
        title = "Subtitles per addon (Nuvio Sift)",
        subtitle = "How many subtitles each addon may list per language, best first. Built-in subtitles always " +
            "show and Sift's are listed first. Recommended: 3.",
        values = SUBTITLES_PER_ADDON_VALUES,
        selected = style.subtitlesPerAddon,
        valueText = if (style.subtitlesPerAddon == 0) "All" else style.subtitlesPerAddon.toString(),
        onValueChange = { count -> onUpdate { setSubtitlesPerAddon(count) } },
        enabled = enabled
    )
    SettingsSectionLabel(text = "Dubtitles (Nuvio Sift)")
    SettingsToggleRow(
        title = "Find dubtitles (Nuvio Sift)",
        subtitle = "With English audio (a dub), compares every English subtitle with what is said and labels " +
            "each one \"Dubtitle: matches X%\", best first. Needs Audio sync and its speech model; samples a " +
            "few stretches of the episode early on. Recommended: on. Light: the speech work is shared with sync.",
        checked = style.siftDubtitles,
        onToggle = { onUpdate { setSiftDubtitles(!style.siftDubtitles) } },
        enabled = enabled
    )
    SettingsToggleRow(
        title = "Auto-switch to best dubtitle (Nuvio Sift)",
        subtitle = "When a subtitle matches the dub at 85% or more and clearly beats the one showing, switches " +
            "to it and fixes its timing, with a notice. Pick another subtitle to go back. Recommended: on.",
        checked = style.siftDubtitleAutoSwitch,
        onToggle = { onUpdate { setSiftDubtitleAutoSwitch(!style.siftDubtitleAutoSwitch) } },
        enabled = enabled && style.siftDubtitles
    )
    SettingsToggleRow(
        title = "Prefer English dub sources for anime (Nuvio Sift)",
        subtitle = "In the source list for anime, sources named \"Dual Audio\", \"Dub\" or multi-audio come first " +
            "in each addon, those that also mention English subtitles first of all. Only changes the order. " +
            "Recommended: on.",
        checked = style.siftPreferDubSources,
        onToggle = { onUpdate { setSiftPreferDubSources(!style.siftPreferDubSources) } },
        enabled = enabled
    )
    SettingsToggleRow(
        title = "Remember last used source and subtitle (Nuvio Sift)",
        subtitle = "For each show, the release you played last (same addon, release group and quality) and " +
            "the subtitle you picked are listed first on the next episode, marked \"Last used\". " +
            "Recommended: on.",
        checked = style.siftLastUsed,
        onToggle = { onUpdate { setSiftLastUsed(!style.siftLastUsed) } },
        enabled = enabled
    )

    SettingsSectionLabel(text = stringResource(R.string.sub_style_label))
    SettingsActionRow(
        title = stringResource(R.string.sub_appearance),
        subtitle = stringResource(R.string.sub_appearance_desc),
        onClick = { onOpenDialog(PlaybackDialog.SUBTITLE_APPEARANCE) },
        enabled = enabled
    )
    SettingsToggleRow(
        title = stringResource(R.string.sub_hdr_style),
        subtitle = stringResource(R.string.sub_hdr_style_sub),
        checked = style.hdrStyleEnabled,
        onToggle = { onUpdate { setSubtitleHdrStyleEnabled(!style.hdrStyleEnabled) } },
        enabled = enabled
    )
    if (style.hdrStyleEnabled) {
        ColorSettingsItem(
            title = stringResource(R.string.sub_hdr_text_color),
            currentColor = Color(style.hdrTextColor),
            onClick = { onOpenDialog(PlaybackDialog.SUBTITLE_HDR_TEXT_COLOR) },
            enabled = enabled
        )
        SliderSettingsItem(
            title = stringResource(R.string.sub_hdr_brightness),
            value = style.hdrBrightness,
            valueText = "${style.hdrBrightness}%",
            minValue = SubtitleStyleSettings.HDR_BRIGHTNESS_MIN,
            maxValue = SubtitleStyleSettings.HDR_BRIGHTNESS_MAX,
            step = 5,
            onValueChange = { brightness -> onUpdate { setSubtitleHdrBrightness(brightness) } },
            enabled = enabled
        )
        SettingsToggleRow(
            title = stringResource(R.string.sub_hdr_dim_player_controls),
            subtitle = stringResource(R.string.sub_hdr_dim_player_controls_sub),
            checked = style.hdrDimPlayerControls,
            onToggle = { onUpdate { setSubtitleHdrDimPlayerControls(!style.hdrDimPlayerControls) } },
            enabled = enabled
        )
    }

    SettingsSectionLabel(text = stringResource(R.string.sub_advanced_section))
    SettingsToggleRow(
        title = stringResource(R.string.sub_libass),
        subtitle = stringResource(R.string.sub_libass_sub),
        checked = settings.useLibass,
        onToggle = { onUpdate { setUseLibass(!settings.useLibass) } },
        enabled = enabled
    )
    if (settings.useLibass) {
        SettingsActionRow(
            title = stringResource(R.string.sub_libass_render_mode),
            subtitle = if (settings.effectiveTunnelingEnabled)
                stringResource(R.string.sub_libass_render_mode_tunneled_sub)
            else
                stringResource(R.string.sub_libass_render_mode_sub),
            value = if (settings.effectiveTunnelingEnabled)
                libassRenderModeLabel(LibassRenderMode.OVERLAY)
            else
                libassRenderModeLabel(settings.libassRenderMode),
            onClick = { onOpenDialog(PlaybackDialog.LIBASS_RENDER_MODE) },
            enabled = !settings.effectiveTunnelingEnabled
        )
        SettingsActionRow(
            title = stringResource(R.string.sub_libass_render_scale),
            subtitle = stringResource(R.string.sub_libass_render_scale_sub),
            value = settings.libassRenderScale.label,
            onClick = { onOpenDialog(PlaybackDialog.LIBASS_RENDER_SCALE) }
        )
    }
}

@Composable
internal fun subtitleLanguageLabel(style: SubtitleStyleSettings): String = when {
    style.preferredLanguage == "none" -> stringResource(R.string.action_none)
    style.isPreferredLanguageSystemDefault -> stringResource(R.string.appearance_language_system)
    else -> AVAILABLE_SUBTITLE_LANGUAGES.find { it.code == style.preferredLanguage }?.displayName
        ?: stringResource(R.string.appearance_language_system)
}

@Composable
private fun libassRenderModeLabel(mode: LibassRenderMode): String = when (mode) {
    LibassRenderMode.VIDEO_EFFECT -> stringResource(R.string.sub_libass_render_mode_video_effect)
    LibassRenderMode.OVERLAY -> stringResource(R.string.sub_libass_render_mode_overlay)
}

@Composable
internal fun SubtitleSettingsDialogs(
    dialog: PlaybackDialog?,
    settings: PlayerSettings,
    onUpdate: PlaybackSettingsUpdate,
    onDismiss: () -> Unit
) {
    val style = settings.subtitleStyle
    when (dialog) {
        PlaybackDialog.SUBTITLE_LANGUAGE -> LanguageSelectionDialog(
            title = stringResource(R.string.sub_preferred_lang),
            selectedLanguage = when {
                style.preferredLanguage == "none" -> null
                style.isPreferredLanguageSystemDefault -> SubtitleLanguageOption.DEVICE
                else -> style.preferredLanguage
            },
            showNoneOption = true,
            extraOptions = listOf(SubtitleLanguageOption.DEVICE to stringResource(R.string.appearance_language_system)),
            onLanguageSelected = { language ->
                onUpdate { setSubtitlePreferredLanguage(language ?: "none") }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.SECONDARY_SUBTITLE_LANGUAGE -> LanguageSelectionDialog(
            title = stringResource(R.string.sub_secondary_lang),
            selectedLanguage = style.secondaryPreferredLanguage,
            showNoneOption = true,
            onLanguageSelected = { language ->
                onUpdate { setSubtitleSecondaryLanguage(language) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.SUBTITLE_APPEARANCE -> SubtitleAppearanceDialog(
            style = style,
            onUpdate = onUpdate,
            onDismiss = onDismiss
        )
        PlaybackDialog.SUBTITLE_HDR_TEXT_COLOR -> ColorSelectionDialog(
            title = stringResource(R.string.sub_hdr_text_color),
            colors = SubtitleSettingsTextColors,
            selectedColor = Color(style.hdrTextColor),
            onColorSelected = { color ->
                onUpdate { setSubtitleHdrTextColor(color.toArgb()) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.LIBASS_RENDER_SCALE -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sub_libass_render_scale),
            options = LibassRenderScale.entries.map { scale ->
                SettingsPickerOption(
                    scale,
                    scale.label,
                    null
                )
            },
            selectedValue = settings.libassRenderScale,
            onOptionSelected = { scale ->
                onUpdate { setLibassRenderScale(scale) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.LIBASS_RENDER_MODE -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sub_libass_render_mode),
            options = listOf(
                SettingsPickerOption(
                    LibassRenderMode.OVERLAY,
                    stringResource(R.string.sub_libass_render_mode_overlay),
                    stringResource(R.string.sub_libass_render_mode_overlay_sub)
                ),
                SettingsPickerOption(
                    LibassRenderMode.VIDEO_EFFECT,
                    stringResource(R.string.sub_libass_render_mode_video_effect),
                    stringResource(R.string.sub_libass_render_mode_video_effect_sub)
                )
            ),
            selectedValue = settings.libassRenderMode,
            onOptionSelected = { mode ->
                onUpdate { setLibassRenderMode(mode) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        else -> Unit
    }
}

/** 1 to 10 subtitles per addon, then All (stored as 0). */
private val SUBTITLES_PER_ADDON_VALUES = (1..10).toList() + 0

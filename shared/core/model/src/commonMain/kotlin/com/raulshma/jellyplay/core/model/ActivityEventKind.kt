package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable

/**
 * The semantic kind of an activity-log entry, folded from its `Type` string
 * ([ActivityLogEntry.eventKind]) — ONE home for the mapping every activity
 * surface draws its glyph and colour from (the admin dashboard's
 * recent-activity timeline, the newsletter's activity digest); **a second
 * hand-fold of type → kind is a defect**.
 *
 * Jellyfin types entries with free-form strings ("UserLockedOut",
 * "AuthenticationFailed", "PlaybackStart", "PluginInstalled", ...) whose exact
 * spelling moves between server versions, so the fold is keyword-based and
 * ORDERED — first match wins — with the alert kinds ahead of the nouns they
 * contain: "UserLockedOut" is a lockout, not a user event, and
 * "AuthenticationFailed" a failure, not a sign-in. An unrecognised type is
 * [SYSTEM], never an error: the log must always render.
 */
@Immutable
enum class ActivityEventKind(vararg val keywords: String) {
    /** An account was locked out ("UserLockedOut"). */
    LOCKED_OUT("locked", "lockout"),

    /** Something failed — an authentication or a scheduled task. */
    FAILED("fail", "error"),

    /** Sign-in / sign-out / session activity. */
    SIGN_IN("login", "logon", "auth", "session", "logout", "sign"),

    /** Playback, streaming and transcoding. */
    PLAYBACK("play", "stream", "transcode"),

    /** Plugin installs, updates and removals. */
    PLUGIN("plugin", "extension"),

    /** Scheduled tasks and library scans. */
    TASK("task", "job", "scheduled", "scan"),

    /** Device access and device management. */
    DEVICE("device"),

    /** Library item changes (added / updated / removed, metadata). */
    LIBRARY("item", "library", "media", "folder", "metadata"),

    /** Account changes — created, updated, deleted, password, policy. */
    USER("user", "password", "profile", "policy"),

    /** Anything unrecognised — the neutral fallback. */
    SYSTEM();

    companion object {
        /** The kind [type] names: the first kind (declaration order) with a keyword inside it. */
        fun of(type: String): ActivityEventKind {
            val lowered = type.lowercase()
            return entries.firstOrNull { kind -> kind.keywords.any { it in lowered } } ?: SYSTEM
        }
    }
}

/** The [ActivityEventKind] of this entry — see the enum's class KDoc for the fold. */
fun ActivityLogEntry.eventKind(): ActivityEventKind = ActivityEventKind.of(type)

package com.marcusrosado.stamp.data

/** Tells whether two links lead to the same photo or video on this phone. */
object MediaKey {
    /**
     * What a gallery item is known by whichever way it was picked: its number in the phone's
     * media list where the link carries it, the link itself otherwise. The suggestions, the photo
     * picker and the file picker each write a different link to the same photo:
     *
     *     content://media/external/images/media/42
     *     content://media/picker/0/com.android.providers.media.photopicker/media/42
     *     content://com.android.providers.media.documents/document/image%3A42
     *
     * A picker link that names another provider is a photo in a cloud, numbered by that cloud.
     */
    fun of(link: String): String =
        FORMS.firstNotNullOfOrNull { it.matchEntire(link) }?.let { "media:" + it.groupValues[1] } ?: link

    private val FORMS = listOf(
        Regex("content://media/[^/]+/(?:images|video)/media/(\\d+)"),
        Regex("content://media/picker[^/]*/\\d+/com\\.(?:google\\.)?android\\.providers\\.media\\.photopicker/media/(\\d+)"),
        Regex("content://com\\.android\\.providers\\.media\\.documents/document/(?:image|video)(?:%3A|:)(\\d+)", RegexOption.IGNORE_CASE),
    )
}

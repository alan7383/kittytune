package com.alananasss.kittytune.domain

/**
 * Shares what a large list of tracks repeats, without changing a single value.
 *
 * Only objects that are `equals` are merged (data classes), so nothing a screen shows
 * can differ from before while duplicate User / TrackPublisherMetadata / string instances
 * across thousands of liked tracks collapse onto shared references.
 */
object TrackCompaction {
    fun compact(tracks: List<Track>): List<Track> {
        if (tracks.size < 2) return tracks
        val pool = Pool()
        return tracks.map(pool::share)
    }

    class Pool {
        private val strings = HashMap<String, String>()
        private val users = HashMap<User, User>()
        private val publishers = HashMap<TrackPublisherMetadata, TrackPublisherMetadata>()

        private fun s(v: String?): String? = v?.let { strings.getOrPut(it) { it } }

        private fun publisher(t: Track): TrackPublisherMetadata? = t.publisherMetadata?.let { full ->
            publishers.getOrPut(full) { full }
        }

        fun share(t: Track): Track {
            val user = t.user?.let { users.getOrPut(it) { it } }
            val publisher = publisher(t)
            val policy = s(t.policy)
            val monetization = s(t.monetizationModel)
            val sharing = s(t.sharing)
            val license = s(t.license)
            val genre = s(t.genre)
            val source = s(t.source)
            return if (user === t.user && publisher === t.publisherMetadata && policy === t.policy &&
                monetization === t.monetizationModel && sharing === t.sharing &&
                license === t.license && genre === t.genre && source === t.source
            ) {
                t
            } else {
                t.copy(
                    user = user,
                    publisherMetadata = publisher,
                    policy = policy,
                    monetizationModel = monetization,
                    sharing = sharing,
                    license = license,
                    genre = genre,
                    source = source,
                )
            }
        }
    }
}

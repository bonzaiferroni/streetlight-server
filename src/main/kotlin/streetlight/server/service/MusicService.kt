package streetlight.server.service

import kampfire.model.HttpProblem
import kampfire.model.Ok
import kampfire.model.Outcome
import klutch.db.model.CallerId
import streetlight.model.music.MusicId
import streetlight.model.music.MusicShareContent
import streetlight.server.model.DataScope

/** The music [musicId] as it is shared, or `null` when it is not. */
suspend fun DataScope.readMusicShare(musicId: MusicId): Outcome<MusicShareContent?> = Ok(dao.music.readShare(musicId))

/** Shares [content] as [callerId]'s, or syncs it when already shared, or fails when its music is another star's. */
suspend fun DataScope.shareMusic(callerId: CallerId, content: MusicShareContent): Outcome<MusicShareContent> {
    if (!content.isValid) return HttpProblem.BadRequest
    return dao.music.share(content, callerId)?.let { Ok(it) } ?: HttpProblem.NotAuthorized
}

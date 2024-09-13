package com.thewizrd.mediacontroller.remote.media

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal fun createPositionInfo(positionMs: Long? = null, player: Player): Player.PositionInfo {
    return player.run {
        Player.PositionInfo(
            0,
            currentMediaItemIndex,
            currentMediaItem,
            0,
            currentPeriodIndex,
            positionMs ?: currentPosition,
            positionMs ?: contentPosition,
            currentAdGroupIndex,
            currentAdIndexInAdGroup
        )
    }
}
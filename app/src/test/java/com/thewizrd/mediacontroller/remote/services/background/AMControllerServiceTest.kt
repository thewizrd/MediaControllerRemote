package com.thewizrd.mediacontroller.remote.services.background

import android.content.Context
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class AMControllerServiceTest {
    @Test
    fun stopServiceIfNeeded_invokesStartService() {
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)

        AMControllerService.stopServiceIfNeeded(context)

        verify(context).startService(anyOrNull())
    }

    @Test
    fun stopServiceIfNeeded_swallowsIllegalStateExceptionInBackground() {
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        doThrow(IllegalStateException("Not allowed to start service Intent in background"))
            .whenever(context)
            .startService(anyOrNull())

        AMControllerService.stopServiceIfNeeded(context)

        verify(context).startService(anyOrNull())
    }

    @Test
    fun stopServiceIfNeeded_rethrowsOtherExceptions() {
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        doThrow(SecurityException("missing permission"))
            .whenever(context)
            .startService(anyOrNull())

        assertThrows(SecurityException::class.java) {
            AMControllerService.stopServiceIfNeeded(context)
        }
    }
}

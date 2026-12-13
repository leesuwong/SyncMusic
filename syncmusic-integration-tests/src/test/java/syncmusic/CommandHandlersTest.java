package syncmusic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import syncmusic.model.UserInfo;
import syncmusic.network.handler.*;

class CommandHandlersTest {
    @Test
    void chatUsesAuthenticatedIdentityAndIndependentServerMessageId() throws Exception {
        var context = mock(CommandContext.class);
        var user = new UserInfo(17, "real_user", "실제 사용자");
        when(context.user()).thenReturn(user);
        when(context.nickname()).thenReturn(user.nickname());
        Message forged = Message.notice("CHAT", "가짜 방장", "안녕하세요 🎵").identified();
        new ChatHandler().handle(context, forged);
        var capture = ArgumentCaptor.forClass(Message.class);
        verify(context).broadcast(capture.capture());
        Message event = capture.getValue();
        assertEquals(user, event.user());
        assertEquals(user.nickname(), event.name());
        assertNotEquals(event.requestId(), event.messageId());
        assertEquals(forged.requestId(), event.requestId());
        assertEquals(event.messageId(), event.inRoom("room").messageId());
    }

    @Test
    void deniedControlNeverReachesPlaybackMutation() throws Exception {
        var context = mock(CommandContext.class);
        Message play = Message.command("PLAY");
        doThrow(new IllegalArgumentException("denied")).when(context).requireControl(play);
        assertThrows(
                IllegalArgumentException.class, () -> new PlaybackHandler().handle(context, play));
        verify(context, never()).play();
    }
}

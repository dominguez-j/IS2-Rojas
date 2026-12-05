from app.application.model.chat_push import DirectMessagePush, PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushNotification


def push_notification_group(notification: PushNotification) -> str:
    if isinstance(notification, IncomingCallPush):
        return f"call:{notification.call_id}"
    if isinstance(notification, DirectMessagePush):
        return f"dm:{notification.conversation_id}"
    return f"channel:{notification.server_id}:{notification.channel_id}"


def push_notification_data(
    notification: PushNotification, recipient: PushRecipient | None
) -> dict[str, str | int | bool]:
    data: dict[str, str | int | bool] = {
        "version": 2 if recipient is not None or isinstance(notification, IncomingCallPush) else 1,
        "notificationGroup": push_notification_group(notification),
    }
    if isinstance(notification, IncomingCallPush):
        data.update(
            scope="call",
            callId=str(notification.call_id),
            recipientUsername=notification.recipient_username,
            video=notification.video,
            expiresAt=notification.expires_at.isoformat(),
        )
    elif isinstance(notification, DirectMessagePush):
        data["messageId"] = str(notification.message_id)
        data.update(scope="dm", conversationId=str(notification.conversation_id))
    else:
        data["messageId"] = str(notification.message_id)
        data.update(
            scope="channel",
            serverId=str(notification.server_id),
            channelId=str(notification.channel_id),
        )
    if recipient is not None:
        data.update(recipientUsername=recipient.username, environment=recipient.environment)
        if recipient.alias:
            data["recipientAlias"] = recipient.alias
    return data


def push_notification_body(notification: PushNotification) -> str:
    if isinstance(notification, IncomingCallPush):
        return f"Llamada entrante de {notification.caller}."
    return notification.content_slice.strip() or "Tenés un mensaje nuevo."


def push_log_identity(notification: PushNotification) -> dict[str, str]:
    if isinstance(notification, IncomingCallPush):
        return {"call_id": str(notification.call_id)}
    return {"message_id": str(notification.message_id)}

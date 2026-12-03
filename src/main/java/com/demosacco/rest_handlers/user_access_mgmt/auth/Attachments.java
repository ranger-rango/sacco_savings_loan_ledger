package com.demosacco.rest_handlers.user_access_mgmt.auth;

import com.demosacco.utils.RequestBody;

import io.undertow.util.AttachmentKey;

public class Attachments
{
    public static final AttachmentKey<UserSession> USER_SESSION = AttachmentKey.create(UserSession.class);
    public static final AttachmentKey<RequestBody> REQUEST_BODY = AttachmentKey.create(RequestBody.class);
}

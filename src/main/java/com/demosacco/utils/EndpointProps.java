package com.demosacco.utils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// import com.demosacco.rest_handlers.user_access_mgmt.auth.ValidateMember;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.FIELD, ElementType.METHOD})
public @interface EndpointProps
{
    String prefixPath();
    String templatePath();
    String httpMethod();
    String[] allowedRoles(); // "ADMINISTRATOR", "TREASURER", "TELLER", "USER", "MEMBER"
    // Class<? extends ValidateMember> validateMemberMethod();
}

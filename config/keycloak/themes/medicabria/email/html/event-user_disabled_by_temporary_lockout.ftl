<#-- Security notice (event-user_disabled_by_temporary_lockout). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("eventUserDisabledByTemporaryLockoutTitle") preheader=msg("eventUserDisabledByTemporaryLockoutPreheader")>
<@layout.greeting/>
<@layout.p>${msg("eventUserDisabledByTemporaryLockoutIntro", realmName)}</@layout.p>
<@layout.facts when=event.date?datetime?string("yyyy-MM-dd HH:mm z") ip=(event.ipAddress)!""/>
<@layout.security>${msg("securityLockout")}</@layout.security>
</@layout.emailLayout>

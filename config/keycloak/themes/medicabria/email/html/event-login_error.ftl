<#-- Security notice (event-login_error). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("eventLoginErrorTitle") preheader=msg("eventLoginErrorPreheader")>
<@layout.greeting/>
<@layout.p>${msg("eventLoginErrorIntro", realmName)}</@layout.p>
<@layout.facts when=event.date?datetime?string("yyyy-MM-dd HH:mm z") ip=(event.ipAddress)!""/>
<@layout.security>${msg("securityNotYou")}</@layout.security>
</@layout.emailLayout>

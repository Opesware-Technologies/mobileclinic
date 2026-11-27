<#-- Security notice (event-update_password). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("eventUpdatePasswordTitle") preheader=msg("eventUpdatePasswordPreheader")>
<@layout.greeting/>
<@layout.p>${msg("eventUpdatePasswordIntro", realmName)}</@layout.p>
<@layout.facts when=event.date?datetime?string("yyyy-MM-dd HH:mm z") ip=(event.ipAddress)!""/>
<@layout.security>${msg("securityNotYou")}</@layout.security>
</@layout.emailLayout>

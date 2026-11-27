<#-- Security notice (event-update_credential). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("eventUpdateCredentialTitle") preheader=msg("eventUpdateCredentialPreheader")>
<@layout.greeting/>
<@layout.p>${msg("eventUpdateCredentialIntro", realmName, msg("credentialType." + (event.getDetail("credential_type")!"unknown")))}</@layout.p>
<@layout.facts when=event.date?datetime?string("yyyy-MM-dd HH:mm z") ip=(event.ipAddress)!""/>
<@layout.security>${msg("securityNotYou")}</@layout.security>
</@layout.emailLayout>

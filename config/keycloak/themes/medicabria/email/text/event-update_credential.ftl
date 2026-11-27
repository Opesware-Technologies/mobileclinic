<#ftl output_format="plainText">
<#-- Security notice (event-update_credential). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("eventUpdateCredentialTitle")>
${msg("eventUpdateCredentialIntro", realmName, msg("credentialType." + (event.getDetail("credential_type")!"unknown")))}

${msg("factWhen")}: ${event.date?datetime?string("yyyy-MM-dd HH:mm z")}
<#if (event.ipAddress)?has_content>${msg("factIp")}: ${event.ipAddress}
</#if>

${msg("securityNotYou")}
</@layout.textLayout>

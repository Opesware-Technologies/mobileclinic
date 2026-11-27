<#ftl output_format="plainText">
<#-- Security notice (event-user_disabled_by_permanent_lockout). Variables: event (date, ipAddress, details), realmName, user. Sent only when the realm has the "email" event listener. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("eventUserDisabledByPermanentLockoutTitle")>
${msg("eventUserDisabledByPermanentLockoutIntro", realmName)}

${msg("factWhen")}: ${event.date?datetime?string("yyyy-MM-dd HH:mm z")}
<#if (event.ipAddress)?has_content>${msg("factIp")}: ${event.ipAddress}
</#if>

${msg("securityLockout")}
</@layout.textLayout>

<#-- Staff invitation / admin-requested actions (execute-actions-email: UPDATE_PASSWORD, CONFIGURE_TOTP, VERIFY_EMAIL, ...). Keycloak 26 also uses this
     template for the admin "reset-password-email" (actions = UPDATE_PASSWORD only): that case gets password wording (k = executeActionsPassword).
     Variables: link, linkExpiration, realmName, requiredActions (action ids), user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<#assign k = (requiredActions?? && requiredActions?size == 1 && requiredActions[0] == "UPDATE_PASSWORD")?then("executeActionsPassword", "executeActions")>
<@layout.emailLayout title=msg(k + "Title") preheader=msg(k + "Preheader")>
<@layout.greeting/>
<@layout.p>${msg(k + "Intro", realmName)}</@layout.p>
<#if k == "executeActions" && requiredActions?? && requiredActions?has_content>
<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:0 0 18px 0;font-family:Arial,Helvetica,sans-serif;font-size:15px;line-height:24px;color:#1F2A37;">
<#list requiredActions as reqActionItem>
<tr><td valign="top" style="padding:0 10px 6px 0;color:#008A6E;font-weight:bold;">${reqActionItem?counter}.</td><td valign="top" style="padding:0 0 6px 0;font-weight:bold;color:#0B2545;">${msg("requiredAction.${reqActionItem}")}</td></tr>
</#list>
</table>
</#if>
<@layout.button link=link label=msg(k + "Button")/>
<#if requiredActions?? && requiredActions?seq_contains("CONFIGURE_TOTP")><@layout.p><span style="font-size:14px;line-height:22px;color:#475467;">${msg("executeActionsTotpHint")}</span></@layout.p></#if>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

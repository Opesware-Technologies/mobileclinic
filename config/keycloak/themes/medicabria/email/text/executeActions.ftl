<#ftl output_format="plainText">
<#-- Staff invitation / admin-requested actions (execute-actions-email). Keycloak 26 also uses this template for the admin "reset-password-email"
     (actions = UPDATE_PASSWORD only): that case gets password wording. Variables: link, linkExpiration, realmName, requiredActions, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<#assign k = (requiredActions?? && requiredActions?size == 1 && requiredActions[0] == "UPDATE_PASSWORD")?then("executeActionsPassword", "executeActions")>
<@layout.textLayout title=msg(k + "Title")>
${msg(k + "Intro", realmName)}

<#if k == "executeActions" && requiredActions?? && requiredActions?has_content>
<#list requiredActions as reqActionItem>
  ${reqActionItem?counter}. ${msg("requiredAction.${reqActionItem}")}
</#list>

</#if>${msg(k + "Button")}:
${link}

<#if requiredActions?? && requiredActions?seq_contains("CONFIGURE_TOTP")>${msg("executeActionsTotpHint")}

</#if>${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

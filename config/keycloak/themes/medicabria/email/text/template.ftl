<#ftl output_format="plainText">
<#-- Medicabria e-mail layout (plain-text part): title, greeting, body, sign-off and the same contact footer as the HTML part. -->
<#macro textLayout title="" name="">
<#if title?has_content>${title}
<#list 1..title?length as i>=</#list>

</#if>
<#if name?has_content>${msg("greetingName", name)}<#elseif (user.firstName)?? && user.firstName?has_content>${msg("greetingName", user.firstName)}<#else>${msg("greeting")}</#if>

<#nested>

${msg("signOff")}
${msg("signature")}

--
Medicabria IHIS · ${msg("footerDevelopedBy")}
${msg("footerHelp")}
medicabria@opeshealthsystems.com
WhatsApp +237 670 416 238 (https://wa.me/237670416238)
https://medicabria.com

${msg("footerAutomated")}
</#macro>

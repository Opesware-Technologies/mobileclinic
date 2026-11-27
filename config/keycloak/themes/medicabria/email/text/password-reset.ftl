<#ftl output_format="plainText">
<#-- Password reset (forgot password, or admin reset-password-email). Variables: link, linkExpiration, realmName, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("passwordResetTitle")>
${msg("passwordResetIntro", realmName)}

${msg("passwordResetButton")}:
${link}

${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

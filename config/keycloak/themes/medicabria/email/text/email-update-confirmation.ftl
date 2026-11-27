<#ftl output_format="plainText">
<#-- Confirm a new e-mail address (UPDATE_EMAIL). Variables: link, newEmail, realmName, linkExpiration, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("emailUpdateConfirmationTitle")>
${msg("emailUpdateConfirmationIntro", newEmail, realmName)}

${msg("emailUpdateConfirmationButton")}:
${link}

${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

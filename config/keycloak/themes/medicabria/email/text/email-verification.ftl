<#ftl output_format="plainText">
<#-- Verify e-mail address (required action VERIFY_EMAIL, admin send-verify-email). Variables: link, linkExpiration, realmName, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("emailVerificationTitle")>
${msg("emailVerificationIntro", realmName)}

${msg("emailVerificationButton")}:
${link}

${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

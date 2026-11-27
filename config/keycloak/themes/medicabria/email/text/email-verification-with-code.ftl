<#ftl output_format="plainText">
<#-- Verify e-mail address with a code. Variables: code, realmName, user. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("emailVerificationCodeTitle")>
${msg("emailVerificationCodeIntro", realmName)}

    ${code}

${msg("securityIgnore")}
</@layout.textLayout>

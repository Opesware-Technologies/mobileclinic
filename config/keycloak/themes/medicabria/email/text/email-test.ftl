<#ftl output_format="plainText">
<#-- SMTP test message (admin console "Test connection", kcadm testSMTPConnection). Variables: realmName, user. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("emailTestTitle")>
${msg("emailTestIntro", realmName)}

${msg("emailTestNote")}
</@layout.textLayout>

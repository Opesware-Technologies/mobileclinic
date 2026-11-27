<#-- SMTP test message (admin console "Test connection", kcadm testSMTPConnection). Variables: realmName, user. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("emailTestTitle") preheader=msg("emailTestPreheader")>
<@layout.greeting/>
<@layout.p>${msg("emailTestIntro", realmName)}</@layout.p>
<@layout.security>${msg("emailTestNote")}</@layout.security>
</@layout.emailLayout>

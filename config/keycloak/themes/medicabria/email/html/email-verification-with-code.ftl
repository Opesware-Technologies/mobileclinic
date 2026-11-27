<#-- Verify e-mail address with a code. Variables: code, realmName, user. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("emailVerificationCodeTitle") preheader=msg("emailVerificationCodePreheader")>
<@layout.greeting/>
<@layout.p>${msg("emailVerificationCodeIntro", realmName)}</@layout.p>
<@layout.code value=code/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

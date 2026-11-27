<#-- Verify e-mail address (required action VERIFY_EMAIL, admin send-verify-email). Variables: link, linkExpiration, realmName, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("emailVerificationTitle") preheader=msg("emailVerificationPreheader")>
<@layout.greeting/>
<@layout.p>${msg("emailVerificationIntro", realmName)}</@layout.p>
<@layout.button link=link label=msg("emailVerificationButton")/>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

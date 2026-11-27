<#-- Password reset (forgot password, or admin reset-password-email). Variables: link, linkExpiration, realmName, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("passwordResetTitle") preheader=msg("passwordResetPreheader")>
<@layout.greeting/>
<@layout.p>${msg("passwordResetIntro", realmName)}</@layout.p>
<@layout.button link=link label=msg("passwordResetButton")/>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

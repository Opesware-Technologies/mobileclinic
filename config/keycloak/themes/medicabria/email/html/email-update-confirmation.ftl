<#-- Confirm a new e-mail address (UPDATE_EMAIL). Variables: link, newEmail, realmName, linkExpiration, user, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("emailUpdateConfirmationTitle") preheader=msg("emailUpdateConfirmationPreheader")>
<@layout.greeting/>
<@layout.p>${msg("emailUpdateConfirmationIntro", newEmail, realmName)}</@layout.p>
<@layout.button link=link label=msg("emailUpdateConfirmationButton")/>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

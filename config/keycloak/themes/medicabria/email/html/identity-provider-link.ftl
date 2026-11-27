<#-- Confirm linking an external identity provider account. Variables: identityProviderDisplayName, identityProviderContext, realmName, link, linkExpiration, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("identityProviderLinkTitle") preheader=msg("identityProviderLinkPreheader", identityProviderDisplayName)>
<@layout.greeting/>
<@layout.p>${msg("identityProviderLinkIntro", identityProviderDisplayName, realmName, identityProviderContext.username)}</@layout.p>
<@layout.button link=link label=msg("identityProviderLinkButton")/>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

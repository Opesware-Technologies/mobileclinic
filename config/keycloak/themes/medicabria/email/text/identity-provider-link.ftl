<#ftl output_format="plainText">
<#-- Confirm linking an external identity provider account. Variables: identityProviderDisplayName, identityProviderContext, realmName, link, linkExpiration, linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("identityProviderLinkTitle")>
${msg("identityProviderLinkIntro", identityProviderDisplayName, realmName, identityProviderContext.username)}

${msg("identityProviderLinkButton")}:
${link}

${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

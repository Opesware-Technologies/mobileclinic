<#-- Organization invitation. Variables: link, linkExpiration, realmName, organization, firstName/lastName (optional), linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.emailLayout title=msg("orgInviteTitle") preheader=msg("orgInvitePreheader", organization.name)>
<#if firstName?? && lastName??><@layout.p>${msg("greetingName", firstName + " " + lastName)}</@layout.p><#else><@layout.p>${msg("greeting")}</@layout.p></#if>
<@layout.p>${msg("orgInviteIntro", organization.name, realmName)}</@layout.p>
<@layout.button link=link label=msg("orgInviteButton")/>
<@layout.expiry text=msg("linkExpires", linkExpirationFormatter(linkExpiration))/>
<@layout.fallback link=link/>
<@layout.security>${msg("securityIgnore")}</@layout.security>
</@layout.emailLayout>

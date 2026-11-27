<#ftl output_format="plainText">
<#-- Organization invitation. Variables: link, linkExpiration, realmName, organization, firstName/lastName (optional), linkExpirationFormatter. -->
<#import "template.ftl" as layout>
<@layout.textLayout title=msg("orgInviteTitle") name=(firstName?? && lastName??)?then(firstName + " " + lastName, "")>
${msg("orgInviteIntro", organization.name, realmName)}

${msg("orgInviteButton")}:
${link}

${msg("linkExpires", linkExpirationFormatter(linkExpiration))}

${msg("securityIgnore")}
</@layout.textLayout>

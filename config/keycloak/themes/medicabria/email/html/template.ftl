<#--
  Medicabria e-mail layout (HTML part). Email-safe: table layout, inline CSS, 600px, no background images, no web fonts.
  The HTML output format escapes every interpolation; these templates never switch escaping off (KeycloakRealmImportTest checks it).
  Colours: navy #0B2545 / #10345F, teal #008A6E, amber #F59E0B (button, navy text on amber for contrast).
  Images: https://medicabria.com/email/logo.png and /email/seal.png (served by the web app).
-->
<#macro emailLayout title="" preheader="">
<!DOCTYPE html>
<html lang="${(locale.language)!"en"}" xmlns="http://www.w3.org/1999/xhtml">
<head>
<meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="x-apple-disable-message-reformatting">
<meta name="color-scheme" content="light">
<meta name="supported-color-schemes" content="light">
<title><#if title?has_content>${title}<#else>Medicabria</#if></title>
</head>
<body style="margin:0;padding:0;background-color:#EEF2F6;-webkit-text-size-adjust:100%;-ms-text-size-adjust:100%;">
<#if preheader?has_content><div style="display:none;max-height:0;overflow:hidden;mso-hide:all;font-size:1px;line-height:1px;color:#EEF2F6;opacity:0;">${preheader}</div></#if>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" bgcolor="#EEF2F6" style="background-color:#EEF2F6;">
<tr><td align="center" style="padding:24px 12px;">
  <table role="presentation" width="600" cellpadding="0" cellspacing="0" border="0" style="width:100%;max-width:600px;border-collapse:separate;">
    <tr><td bgcolor="#FFFFFF" style="background-color:#FFFFFF;border-radius:10px 10px 0 0;padding:22px 32px 18px 32px;border:1px solid #DCE3EA;border-bottom:0;">
      <a href="https://medicabria.com" style="text-decoration:none;"><img src="https://medicabria.com/email/logo.png" width="180" alt="Medicabria" style="display:block;width:180px;max-width:180px;height:auto;border:0;outline:none;text-decoration:none;color:#0B2545;font-family:Arial,Helvetica,sans-serif;font-size:22px;font-weight:bold;"></a>
    </td></tr>
    <tr><td style="font-size:0;line-height:0;">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0"><tr>
        <td width="70%" height="4" bgcolor="#0B2545" style="background-color:#0B2545;height:4px;font-size:0;line-height:0;">&nbsp;</td>
        <td width="20%" height="4" bgcolor="#008A6E" style="background-color:#008A6E;height:4px;font-size:0;line-height:0;">&nbsp;</td>
        <td width="10%" height="4" bgcolor="#F59E0B" style="background-color:#F59E0B;height:4px;font-size:0;line-height:0;">&nbsp;</td>
      </tr></table>
    </td></tr>
    <tr><td bgcolor="#FFFFFF" style="background-color:#FFFFFF;padding:30px 32px 8px 32px;border-left:1px solid #DCE3EA;border-right:1px solid #DCE3EA;font-family:Arial,Helvetica,sans-serif;font-size:15px;line-height:24px;color:#1F2A37;">
      <#if title?has_content><h1 style="margin:0 0 18px 0;font-family:Arial,Helvetica,sans-serif;font-size:23px;line-height:30px;font-weight:bold;color:#0B2545;">${title}</h1></#if>
      <#nested>
    </td></tr>
    <tr><td bgcolor="#FFFFFF" style="background-color:#FFFFFF;padding:8px 32px 28px 32px;border-left:1px solid #DCE3EA;border-right:1px solid #DCE3EA;font-family:Arial,Helvetica,sans-serif;font-size:15px;line-height:24px;color:#1F2A37;">
      <p style="margin:0;">${msg("signOff")}<br><strong style="color:#0B2545;">${msg("signature")}</strong></p>
    </td></tr>
    <tr><td bgcolor="#F4F7FA" style="background-color:#F4F7FA;border:1px solid #DCE3EA;border-radius:0 0 10px 10px;padding:22px 32px 24px 32px;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:20px;color:#475467;">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0"><tr>
        <td width="72" valign="top" style="padding:0 16px 0 0;"><img src="https://medicabria.com/email/seal.png" width="56" height="56" alt="${msg("sealAlt")}" style="display:block;width:56px;height:56px;border:0;outline:none;"></td>
        <td valign="top" style="font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:20px;color:#475467;">
          <strong style="color:#10345F;">Medicabria IHIS</strong> &middot; ${msg("footerDevelopedBy")}<br>
          ${msg("footerHelp")}<br>
          <a href="mailto:medicabria@opeshealthsystems.com" style="color:#008A6E;text-decoration:underline;">medicabria@opeshealthsystems.com</a><br>
          WhatsApp <a href="https://wa.me/237670416238" style="color:#008A6E;text-decoration:underline;">+237 670 416 238</a> &middot; <a href="https://medicabria.com" style="color:#008A6E;text-decoration:underline;">medicabria.com</a>
        </td>
      </tr></table>
      <p style="margin:16px 0 0 0;font-size:12px;line-height:18px;color:#667085;">${msg("footerAutomated")}</p>
    </td></tr>
  </table>
</td></tr>
</table>
</body>
</html>
</#macro>

<#-- "Hello Ada," or "Hello," (first name escaped by the HTML output format) -->
<#macro greeting>
<p style="margin:0 0 16px 0;"><#if (user.firstName)?? && user.firstName?has_content>${msg("greetingName", user.firstName)}<#else>${msg("greeting")}</#if></p>
</#macro>

<#macro p>
<p style="margin:0 0 16px 0;"><#nested></p>
</#macro>

<#-- bulletproof button: a padded table cell (all clients) plus a VML round rectangle for Outlook on Windows -->
<#macro button link label>
<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:8px 0 22px 0;"><tr><td align="left">
<!--[if mso]><v:roundrect xmlns:v="urn:schemas-microsoft-com:vml" xmlns:w="urn:schemas-microsoft-com:office:word" href="${link}" style="height:48px;v-text-anchor:middle;width:280px;" arcsize="13%" strokecolor="#D98A06" fillcolor="#F59E0B"><w:anchorlock/><center style="color:#0B2545;font-family:Arial,Helvetica,sans-serif;font-size:16px;font-weight:bold;">${label}</center></v:roundrect><![endif]-->
<!--[if !mso]><!-- --><table role="presentation" cellpadding="0" cellspacing="0" border="0"><tr><td align="center" bgcolor="#F59E0B" style="background-color:#F59E0B;border-radius:6px;border:1px solid #D98A06;">
<a href="${link}" target="_blank" style="display:inline-block;padding:13px 30px;font-family:Arial,Helvetica,sans-serif;font-size:16px;line-height:20px;font-weight:bold;color:#0B2545;text-decoration:none;border-radius:6px;">${label}</a>
</td></tr></table><!--<![endif]-->
</td></tr></table>
</#macro>

<#-- the raw link for clients that block buttons -->
<#macro fallback link>
<p style="margin:0 0 16px 0;font-size:13px;line-height:20px;color:#475467;">${msg("linkFallback")}<br><a href="${link}" target="_blank" style="color:#008A6E;text-decoration:underline;word-break:break-all;">${link}</a></p>
</#macro>

<#macro expiry text>
<p style="margin:0 0 16px 0;font-size:14px;line-height:22px;color:#1F2A37;"><strong style="color:#10345F;">&#9201; ${text}</strong></p>
</#macro>

<#-- plain-language security line, teal accent -->
<#macro security>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin:6px 0 18px 0;"><tr>
<td width="4" bgcolor="#008A6E" style="background-color:#008A6E;width:4px;font-size:0;line-height:0;">&nbsp;</td>
<td bgcolor="#E8F5F1" style="background-color:#E8F5F1;padding:12px 16px;font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:21px;color:#10345F;"><#nested></td>
</tr></table>
</#macro>

<#-- one-time code, large and spaced -->
<#macro code value>
<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:4px 0 20px 0;"><tr>
<td bgcolor="#F4F7FA" style="background-color:#F4F7FA;border:1px solid #DCE3EA;border-radius:6px;padding:14px 24px;font-family:'Courier New',Courier,monospace;font-size:28px;line-height:32px;font-weight:bold;letter-spacing:6px;color:#0B2545;">${value}</td>
</tr></table>
</#macro>

<#-- "When / Where" facts of a security notice -->
<#macro facts when="" ip="">
<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:0 0 18px 0;font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:22px;color:#1F2A37;">
<#if when?has_content><tr><td style="padding:0 16px 4px 0;color:#475467;">${msg("factWhen")}</td><td style="padding:0 0 4px 0;font-weight:bold;">${when}</td></tr></#if>
<#if ip?has_content><tr><td style="padding:0 16px 4px 0;color:#475467;">${msg("factIp")}</td><td style="padding:0 0 4px 0;font-weight:bold;">${ip}</td></tr></#if>
</table>
</#macro>

Deno.serve((req) => {
  const incoming = new URL(req.url);
  const merchantId = incoming.searchParams.get("merchantIdInPayPal");
  const permissionsGranted = incoming.searchParams.get("permissionsGranted") ?? "false";
  if (!merchantId) return new Response("PayPal seller setup was not completed. Return to SIDEHUSTLE UK and try again.", { status: 400 });
  const target = new URL("https://sidehustle-uk.pages.dev/");
  target.searchParams.set("seller", "return");
  target.searchParams.set("merchantIdInPayPal", merchantId);
  target.searchParams.set("permissionsGranted", permissionsGranted);
  for (const key of ["consentStatus", "accountStatus", "isEmailConfirmed"]) {
    const value = incoming.searchParams.get(key);
    if (value) target.searchParams.set(key, value);
  }
  return Response.redirect(target.toString(), 302);
});
Deno.serve((req) => {
  const incoming = new URL(req.url);
  const orderId = incoming.searchParams.get("orderId");
  const token = incoming.searchParams.get("token");
  if (!orderId || !token) return new Response("Missing PayPal return details. Return to SIDEHUSTLE UK and check your order.", { status: 400 });
  const target = new URL("https://sidehustle-uk.pages.dev/");
  target.searchParams.set("paypal", "return");
  target.searchParams.set("orderId", orderId);
  target.searchParams.set("token", token);
  const payerId = incoming.searchParams.get("PayerID");
  if (payerId) target.searchParams.set("PayerID", payerId);
  return Response.redirect(target.toString(), 302);
});
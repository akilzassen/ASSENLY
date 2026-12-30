import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{status,headers:{...cors,"Content-Type":"application/json"}});
Deno.serve(async(req)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return json({error:"Method not allowed"},405);
 try{
  const auth=req.headers.get("Authorization")??"";
  if(!auth.startsWith("Bearer "))return json({error:"Sign in required."},401);
  const url=Deno.env.get("SUPABASE_URL")!,anon=Deno.env.get("SUPABASE_ANON_KEY")!,service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const userClient=createClient(url,anon,{global:{headers:{Authorization:auth}}});
  const {data:{user},error}=await userClient.auth.getUser();
  if(error||!user)return json({error:"Your session is invalid."},401);
  const clientId=Deno.env.get("PAYPAL_CLIENT_ID"),secret=Deno.env.get("PAYPAL_CLIENT_SECRET");
  if(!clientId||!secret)return json({error:"PayPal sandbox credentials are not configured in Supabase."},503);
  const base=Deno.env.get("PAYPAL_API_BASE")??"https://api-m.sandbox.paypal.com";
  const tokenRes=await fetch(`${base}/v1/oauth2/token`,{method:"POST",headers:{Authorization:`Basic ${btoa(`${clientId}:${secret}`)}`,"Content-Type":"application/x-www-form-urlencoded"},body:"grant_type=client_credentials"});
  const token=await tokenRes.json();
  if(!tokenRes.ok)throw new Error(token.error_description??"PayPal authentication failed.");
  const referralRes=await fetch(`${base}/v2/customer/partner-referrals`,{
   method:"POST",
   headers:{Authorization:`Bearer ${token.access_token}`,"Content-Type":"application/json",...(Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID")?{"PayPal-Partner-Attribution-Id":Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID")!}:{})},
   body:JSON.stringify({
    tracking_id:user.id,
    operations:[{operation:"API_INTEGRATION",api_integration_preference:{rest_api_integration:{
     integration_method:"PAYPAL",integration_type:"THIRD_PARTY",
     third_party_details:{features:["PAYMENT","REFUND","PARTNER_FEE","DELAY_FUNDS_DISBURSEMENT"]}
    }}}],
    products:["EXPRESS_CHECKOUT"],
    legal_consents:[{type:"SHARE_DATA_CONSENT",granted:true}],
    partner_config_override:{return_url:"https://qhxijnrnbnuxbymgeaqx.supabase.co/functions/v1/paypal-seller-return",return_url_description:"Return to SIDEHUSTLE UK"}
   })
  });
  const referral=await referralRes.json();
  if(!referralRes.ok)throw new Error(referral.message??referral.details?.[0]?.description??"PayPal seller onboarding could not be started.");
  const action=referral.links?.find((x:{rel:string;href:string})=>x.rel==="action_url");
  if(!action?.href)throw new Error("PayPal did not provide a seller onboarding link.");
  const admin=createClient(url,service);
  const {error:saveError}=await admin.from("seller_payment_accounts").upsert({
   seller_id:user.id,provider:"paypal",onboarding_status:"pending",charges_enabled:false,payouts_enabled:false
  },{onConflict:"seller_id,provider"});
  if(saveError)throw saveError;
  return json({actionUrl:action.href});
 }catch(e){return json({error:e instanceof Error?e.message:"Unable to start PayPal seller onboarding."},400);}
});
const SUPABASE_URL="https://qhxijnrnbnuxbymgeaqx.supabase.co";
const SUPABASE_KEY="sb_publishable_-TcsByZqlEVLWTv_jx35rg_P_1B-z1H";
const $=id=>document.getElementById(id);
let accessToken=sessionStorage.getItem("shuk_access_token")||"",currentUser=null,allListings=[],selectedType="",selectedCategory="";
const headers=(extra={})=>({apikey:SUPABASE_KEY,Authorization:accessToken?"Bearer "+accessToken:"Bearer "+SUPABASE_KEY,"Content-Type":"application/json",...extra});
const esc=(v="")=>String(v).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const money=row=>row.price_label||(row.price_pence!=null?new Intl.NumberFormat("en-GB",{style:"currency",currency:"GBP"}).format(row.price_pence/100):"Price on request");
const typeLabel=t=>({item:"For sale",sale:"For sale",swap:"Swap & trade",service:"Service",gig:"Gig",business:"Business"})[t]||t||"Marketplace";
function toast(message){$("toast").textContent=message;$("toast").classList.remove("hidden");clearTimeout(toast.timer);toast.timer=setTimeout(()=>$("toast").classList.add("hidden"),3200)}
async function loadListings(){
 $("resultCount").textContent="Loading marketplace…";$("listingGrid").classList.remove("hidden");$("emptyState").classList.add("hidden");
 try{
  const url=SUPABASE_URL+"/rest/v1/listings?select=id,title,description,category,listing_type,price_pence,price_label,location_name,postcode_area,condition,offers_enabled,created_at,status&status=eq.active&order=created_at.desc&limit=80";
  const res=await fetch(url,{headers:headers()});if(!res.ok)throw new Error("Marketplace listings could not be loaded. Please refresh.");
  allListings=await res.json();const ids=allListings.map(x=>x.id);let photos={};
  if(ids.length){const q=SUPABASE_URL+"/rest/v1/listing_images?select=listing_id,storage_path,sort_order&listing_id=in.("+ids.join(",")+")&order=sort_order.asc";const pr=await fetch(q,{headers:headers()});if(pr.ok){for(const p of await pr.json())if(!photos[p.listing_id])photos[p.listing_id]=SUPABASE_URL+"/storage/v1/object/public/listing-photos/"+String(p.storage_path).split("/").map(encodeURIComponent).join("/");}}
  allListings=allListings.map(x=>({...x,image:photos[x.id]||""}));renderListings();
 }catch(e){$("listingGrid").innerHTML='<div class="loading-state">'+esc(e.message)+'</div>';$("resultCount").textContent="Marketplace unavailable";}
}
function renderListings(){
 const term=$("searchInput").value.trim().toLowerCase();
 const filtered=allListings.filter(x=>(!selectedType||x.listing_type===selectedType)&&(!selectedCategory||String(x.category||"").toLowerCase()===selectedCategory.toLowerCase())&&(!term||[x.title,x.description,x.category,x.location_name,x.postcode_area].join(" ").toLowerCase().includes(term)));
 $("resultCount").textContent=filtered.length+" listing"+(filtered.length===1?"":"s")+" found";
 $("listingGrid").innerHTML=filtered.map(x=>'<article class="listing-card" data-id="'+esc(x.id)+'" tabindex="0" role="button" aria-label="View '+esc(x.title)+'"><div class="listing-image">'+(x.image?'<img loading="lazy" src="'+esc(x.image)+'" alt="'+esc(x.title)+'">':'✳')+'<span class="listing-tag">'+esc(typeLabel(x.listing_type))+'</span></div><div class="listing-content"><div class="listing-category">'+esc(x.category||"Marketplace")+'</div><h3>'+esc(x.title)+'</h3><div class="listing-price">'+esc(money(x))+'</div><div class="listing-location">'+esc(x.location_name||x.postcode_area||"United Kingdom")+'</div></div></article>').join("");
 $("emptyState").classList.toggle("hidden",filtered.length!==0);$("listingGrid").classList.toggle("hidden",filtered.length===0);
 document.querySelectorAll(".listing-card").forEach(el=>{const open=()=>showListing(el.dataset.id);el.addEventListener("click",open);el.addEventListener("keydown",e=>{if(e.key==="Enter"||e.key===" "){e.preventDefault();open()}})});
}
function showListing(id){
 const x=allListings.find(v=>v.id===id);if(!x)return;
 $("listingDetail").innerHTML=(x.image?'<img class="detail-image" src="'+esc(x.image)+'" alt="'+esc(x.title)+'">':'<div class="detail-image" aria-hidden="true"></div>')+'<span class="detail-type">'+esc(typeLabel(x.listing_type))+' · '+esc(x.category||"Marketplace")+'</span><h2 id="detailTitle">'+esc(x.title)+'</h2><div class="detail-price">'+esc(money(x))+'</div><p class="detail-description">'+esc(x.description||"The seller has not added a description yet.")+'</p><div class="detail-location">⌖ '+esc(x.location_name||x.postcode_area||"United Kingdom")+(x.condition?" · "+esc(x.condition):"")+'</div><button class="button button-dark button-full" id="contactSeller">'+(accessToken?"Continue in app":"Log in to contact seller")+' <span>↗</span></button>';
 $("listingModal").classList.remove("hidden");
 $("contactSeller").addEventListener("click",()=>{closeListing();if(!accessToken)openAuth("login");else toast("Seller messaging is not yet available on the website. Please use the SideHustle app.");});
}
function closeListing(){$("listingModal").classList.add("hidden")}
function openAuth(mode="signup"){$("authModal").classList.remove("hidden");setMode(mode)}
function closeAuth(){$("authModal").classList.add("hidden")}
function setMode(mode){document.querySelectorAll(".auth-tab").forEach(b=>b.classList.toggle("active",b.dataset.mode===mode));const signup=mode==="signup";$("nameLabel").classList.toggle("hidden",!signup);$("displayName").required=signup;$("authTitle").textContent=signup?"Your next move starts here.":"Welcome back."; $("authIntro").textContent=signup?"Create an account to buy, sell, swap and discover.":"Log in to continue to SideHustle UK."; $("authSubmit").innerHTML=signup?"Create free account <span>↗</span>":"Log in <span>↗</span>";$("password").autocomplete=signup?"new-password":"current-password";$("authMessage").textContent="";$("authForm").dataset.mode=mode;}
async function authSubmit(e){
 e.preventDefault();const signup=$("authForm").dataset.mode==="signup",email=$("email").value.trim(),password=$("password").value,btn=$("authSubmit");btn.disabled=true;btn.textContent="Please wait…";$("authMessage").textContent="";
 try{const endpoint=signup?"/auth/v1/signup":"/auth/v1/token?grant_type=password",payload=signup?{email,password,data:{display_name:$("displayName").value.trim()}}:{email,password};const res=await fetch(SUPABASE_URL+endpoint,{method:"POST",headers:{apikey:SUPABASE_KEY,"Content-Type":"application/json"},body:JSON.stringify(payload)});const data=await res.json();if(!res.ok)throw new Error(data.msg||data.message||data.error_description||"Please check your details and try again.");if(data.access_token){accessToken=data.access_token;sessionStorage.setItem("shuk_access_token",accessToken);currentUser=data.user;updateAccount();closeAuth();toast("Welcome to SideHustle UK.");}else{$("authMessage").textContent="Account created. Check your email to verify your address, then log in.";}
 }catch(err){$("authMessage").textContent=err.message;}finally{btn.disabled=false;setMode($("authForm").dataset.mode);}
}
function updateAccount(){const signed=!!accessToken;$("signInOpen").classList.toggle("hidden",signed);$("joinOpen").classList.toggle("hidden",signed);$("signOut").classList.toggle("hidden",!signed)}
async function restoreSession(){if(!accessToken){updateAccount();return}try{const r=await fetch(SUPABASE_URL+"/auth/v1/user",{headers:headers()});if(r.ok)currentUser=await r.json();else{accessToken="";sessionStorage.removeItem("shuk_access_token")}}catch{}updateAccount()}
document.querySelectorAll("[data-type]").forEach(b=>b.addEventListener("click",()=>{selectedType=b.dataset.type;document.querySelectorAll("[data-type]").forEach(x=>x.classList.toggle("active",x===b));renderListings()}));
document.querySelectorAll("[data-category]").forEach(b=>b.addEventListener("click",()=>{selectedCategory=b.dataset.category;document.querySelectorAll("[data-category]").forEach(x=>x.classList.toggle("selected",x===b));$("categoryFilter")?.value;renderListings();$("marketplace").scrollIntoView({behavior:"smooth"})}));
$("searchButton").addEventListener("click",renderListings);$("searchInput").addEventListener("input",renderListings);$("refreshButton").addEventListener("click",loadListings);
["signInOpen"].forEach(id=>$(id).addEventListener("click",()=>openAuth("login")));["joinOpen","heroJoin","emptyJoin","howJoin","ctaJoin"].forEach(id=>$(id).addEventListener("click",()=>openAuth("signup")));
$("modalClose").addEventListener("click",closeAuth);$("authModal").addEventListener("click",e=>{if(e.target===$("authModal"))closeAuth()});$("detailClose").addEventListener("click",closeListing);$("listingModal").addEventListener("click",e=>{if(e.target===$("listingModal"))closeListing()});
document.querySelectorAll(".auth-tab").forEach(b=>b.addEventListener("click",()=>setMode(b.dataset.mode)));$("authForm").addEventListener("submit",authSubmit);
$("signOut").addEventListener("click",()=>{accessToken="";currentUser=null;sessionStorage.removeItem("shuk_access_token");updateAccount();toast("You have logged out.")});
document.addEventListener("keydown",e=>{if(e.key==="Escape"){closeAuth();closeListing()}});
$("year").textContent=new Date().getFullYear();restoreSession();loadListings();
if("serviceWorker"in navigator&&location.protocol.startsWith("http"))window.addEventListener("load",()=>navigator.serviceWorker.register("./sw.js").catch(()=>{}));
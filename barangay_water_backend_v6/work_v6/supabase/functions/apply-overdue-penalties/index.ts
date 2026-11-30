// Scheduled Supabase Edge Function: apply-overdue-penalties
// Configure a daily Supabase scheduled invocation with the service-role bearer secret.
// This endpoint intentionally rejects ordinary anon/authenticated callers.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{
 status,headers:{"Content-Type":"application/json"},
});
Deno.serve(async(req:Request)=>{
 if(req.method!=="POST")return json({error:"Method not allowed"},405);
 const url=Deno.env.get("SUPABASE_URL");
 const service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
 if(!url||!service)return json({error:"Server configuration missing"},500);
 if(req.headers.get("Authorization")!==`Bearer ${service}`)return json({error:"Forbidden"},403);
 const admin=createClient(url,service,{auth:{persistSession:false,autoRefreshToken:false}});
 const {data:settings,error}=await admin.from("association_billing_settings").select("association_id");
 if(error)return json({error:"Could not load association billing settings"},500);
 const results=[];
 for(const row of settings??[]){
  const {data,error:rpcError}=await admin.rpc("apply_overdue_penalties",{p_association_id:row.association_id});
  results.push({association_id:row.association_id,result:data,error:rpcError?.message??null});
 }
 return json({processed:results.length,results});
});

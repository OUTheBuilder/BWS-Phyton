// Public, read-only directory for the consumer application selector.
// Exposes only active association names and their barangay names; no contact or account data.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
};
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "Content-Type": "application/json" },
});

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "GET") return json({ error: "Method not allowed" }, 405);
  const url = Deno.env.get("SUPABASE_URL");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !service) return json({ error: "Server configuration missing" }, 500);
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await admin.from("associations")
    .select("id,name,barangays(name)").eq("is_active", true).order("name", { ascending: true });
  if (error) return json({ error: "Association directory is temporarily unavailable" }, 503);
  const items = (data ?? []).map((row: any) => ({
    id: row.id, name: row.name, barangay_name: row.barangays?.name ?? "Barangay",
  }));
  return json({ items });
});

// Supabase Edge Function: sync-meter-readings
// Client sends locally queued submissions; the database RPC performs all
// tenant, device, assignment, idempotency, and latest-valid-capture checks atomically.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const respond = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "Content-Type": "application/json" },
});

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return respond({ error: "Method not allowed" }, 405);

  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!url || !anonKey) return respond({ error: "Server configuration missing" }, 500);

  const authorization = req.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return respond({ error: "Authentication required" }, 401);

  const client = createClient(url, anonKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: authData, error: authError } = await client.auth.getUser();
  if (authError || !authData.user) return respond({ error: "Invalid or expired session" }, 401);

  let body: { submissions?: unknown };
  try { body = await req.json(); } catch { return respond({ error: "Invalid JSON body" }, 400); }
  if (!Array.isArray(body.submissions) || body.submissions.length < 1 || body.submissions.length > 100) {
    return respond({ error: "submissions must contain 1 to 100 queued readings" }, 400);
  }

  const { data, error } = await client.rpc("sync_meter_reading_submissions", {
    p_submissions: body.submissions,
  });
  if (error) {
    const status = error.code === "42501" ? 403 :
      error.code === "28000" ? 401 :
      error.code === "22023" ? 400 : 500;
    return respond({ error: error.message, code: error.code ?? "SYNC_FAILED" }, status);
  }
  return respond({ user_id: authData.user.id, ...data });
});

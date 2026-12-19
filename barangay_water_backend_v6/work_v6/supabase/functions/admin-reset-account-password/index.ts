// Admin-assisted password recovery. The temporary password is returned once
// to an authorized association administrator for secure offline delivery.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";

function makeTemporaryPassword(): string {
  const bytes = new Uint8Array(20);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, byte => alphabet[byte % alphabet.length]).join("");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return json({ error: "Server configuration missing" }, 500);

  const authorization = req.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);
  const caller = createClient(url, anon, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: callerData, error: callerError } = await caller.auth.getUser();
  if (callerError || !callerData.user) return json({ error: "Invalid or expired session" }, 401);

  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const associationId = String(body.association_id ?? "");
  const targetUserId = String(body.target_user_id ?? "");
  if (!uuidPattern.test(associationId) || !uuidPattern.test(targetUserId))
    return json({ error: "Valid association_id and target_user_id are required" }, 400);
  if (targetUserId === callerData.user.id)
    return json({ error: "Use the Change Password screen to change your own password" }, 400);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: target, error: targetError } = await admin
    .from("user_profiles")
    .select("id,account_type,consumer_id,is_active,username")
    .eq("id", targetUserId)
    .maybeSingle();
  if (targetError || !target || target.is_active !== true)
    return json({ error: "Active target account was not found" }, 404);
  if (!["consumer", "staff"].includes(target.account_type))
    return json({ error: "Only consumer and staff accounts can be reset by an association administrator" }, 403);

  const permission = target.account_type === "consumer" ? "consumer.manage" : "staff.manage";
  const { data: allowed, error: permissionError } = await caller.rpc("has_association_permission", {
    target_association: associationId,
    required_permission: permission,
  });
  if (permissionError || allowed !== true)
    return json({ error: "You are not authorized to reset this account in the selected association" }, 403);

  const { data: membership, error: membershipError } = await admin
    .from("association_memberships")
    .select("id")
    .eq("user_id", targetUserId)
    .eq("association_id", associationId)
    .eq("is_active", true)
    .maybeSingle();
  if (membershipError || !membership)
    return json({ error: "Target account is not an active member of this association" }, 403);

  if (target.account_type === "consumer") {
    if (!target.consumer_id) return json({ error: "Consumer account is not linked to a consumer record" }, 409);
    const { data: consumer, error: consumerError } = await admin
      .from("consumers").select("id")
      .eq("id", target.consumer_id).eq("association_id", associationId)
      .eq("status", "active").maybeSingle();
    if (consumerError || !consumer)
      return json({ error: "Consumer record does not belong to this association" }, 403);
  }

  const temporaryPassword = makeTemporaryPassword();
  const { error: profileError } = await admin.from("user_profiles")
    .update({ must_change_password: true })
    .eq("id", targetUserId);
  if (profileError) return json({ error: "Could not prepare the account for a forced password change" }, 500);

  const { error: passwordError } = await admin.auth.admin.updateUserById(targetUserId, {
    password: temporaryPassword,
  });
  if (passwordError) {
    await admin.from("user_profiles").update({ must_change_password: false }).eq("id", targetUserId);
    return json({ error: "Could not update account password; the original password remains active" }, 500);
  }

  const { error: revokeError } = await admin.rpc("revoke_user_sessions", { p_user_id: targetUserId });
  await admin.from("audit_logs").insert({
    association_id: associationId,
    actor_user_id: callerData.user.id,
    action: "account.password.admin_reset",
    entity_type: target.account_type,
    entity_id: targetUserId,
    change_summary: "Administrator issued a one-time temporary password; user must change it at next sign-in",
  });

  return json({
    user_id: targetUserId,
    username: target.username,
    temporary_password: temporaryPassword,
    must_change_password: true,
    sessions_revoked: !revokeError,
    message: revokeError
      ? "Password reset. Existing access tokens may remain valid until expiry; deliver the temporary password securely."
      : "Password reset and refresh sessions revoked. Deliver the temporary password securely.",
  });
});

// Edge Function: livekit-token — تطلّع توكن LiveKit للمذيع (نشر) أو المشاهد (استقبال فقط)
import { createClient } from "jsr:@supabase/supabase-js@2";
import { create, getNumericDate } from "https://deno.land/x/djwt@v3.0.2/mod.ts";

const json = (o: unknown, status = 200) =>
  new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  try {
    const auth = req.headers.get("Authorization") ?? "";
    const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
      global: { headers: { Authorization: auth } },
    });
    const { data: u } = await sb.auth.getUser();
    if (!u?.user) return json({ error: "unauthorized" }, 401);

    const { live_id } = await req.json();
    const { data: live } = await sb.from("lives").select("id,host_id,status").eq("id", live_id).single();
    if (!live || live.status !== "live") return json({ error: "live_not_found" }, 404);

    const isHost = live.host_id === u.user.id;
    const key = await crypto.subtle.importKey(
      "raw", new TextEncoder().encode(Deno.env.get("LIVEKIT_API_SECRET")!),
      { name: "HMAC", hash: "SHA-256" }, false, ["sign"],
    );
    const token = await create({ alg: "HS256", typ: "JWT" }, {
      iss: Deno.env.get("LIVEKIT_API_KEY"),
      sub: u.user.id,
      name: u.user.id,
      nbf: getNumericDate(0),
      exp: getNumericDate(60 * 60 * 4),
      video: { room: live_id, roomJoin: true, canPublish: isHost, canSubscribe: true, canPublishData: isHost },
    }, key);
    return json({ token, url: Deno.env.get("LIVEKIT_URL"), host: isHost });
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});

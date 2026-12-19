-- VYRO | 002_security.sql | الصلاحيات وسياسات RLS
create function public.has_role(variadic r text[]) returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from profiles where id = auth.uid() and role = any(r) and not banned)
$$;
create function public.is_staff() returns boolean language sql stable security definer set search_path = public as $$ select public.has_role('admin','moderator','support') $$;
create function public.is_admin() returns boolean language sql stable security definer set search_path = public as $$ select public.has_role('admin') $$;
create function public.not_banned() returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from profiles where id = auth.uid() and not banned)
$$;
create function public.is_minor(u uuid) returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((select extract(year from now())::int - birth_year < 18 from profiles where id = u), true)
$$;
create function public.can_message(s uuid, r uuid) returns boolean language sql stable security definer set search_path = public as $$
  select s <> r
    and not exists (select 1 from blocks where (blocker_id = s and blocked_id = r) or (blocker_id = r and blocked_id = s))
    and case (select dm_policy from profiles where id = r)
          when 'none' then false
          when 'followers' then exists (select 1 from follows where follower_id = s and followee_id = r)
          else true end
$$;

do $$ declare t text; begin
  foreach t in array array['profiles','wallets','ledger','posts','likes','saves','follows','blocks','comments','messages','notifications','reports','gifts','coin_packages','topup_requests','lives','live_viewers','live_comments','gift_sends','app_settings','audit_log'] loop
    execute format('alter table public.%I enable row level security', t);
  end loop;
end $$;

-- profiles
create policy p_sel on public.profiles for select to authenticated using (true);
create policy p_upd on public.profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());
revoke update on public.profiles from authenticated, anon;
grant update (display_name, avatar_url, cover_url, bio, is_private, dm_policy) on public.profiles to authenticated;
revoke insert, delete on public.profiles from authenticated, anon;

-- wallets & ledger: قراءة فقط، التعديل من الدوال فقط
create policy w_sel on public.wallets for select to authenticated using (user_id = auth.uid() or public.is_staff());
create policy l_sel on public.ledger for select to authenticated using (user_id = auth.uid() or public.has_role('admin','support'));
revoke insert, update, delete on public.wallets, public.ledger from authenticated, anon;

-- posts
create policy po_sel on public.posts for select to authenticated using (
  user_id = auth.uid() or public.is_staff() or (
    status = 'active'
    and not exists (select 1 from blocks b where (b.blocker_id = posts.user_id and b.blocked_id = auth.uid()) or (b.blocker_id = auth.uid() and b.blocked_id = posts.user_id))
    and ((privacy = 'public' and (not (select pr.is_private from profiles pr where pr.id = posts.user_id)
          or exists (select 1 from follows f where f.follower_id = auth.uid() and f.followee_id = posts.user_id)))
      or (privacy = 'friends'
          and exists (select 1 from follows f where f.follower_id = auth.uid() and f.followee_id = posts.user_id)
          and exists (select 1 from follows f where f.follower_id = posts.user_id and f.followee_id = auth.uid())))));
create policy po_ins on public.posts for insert to authenticated with check (user_id = auth.uid() and public.not_banned());
create policy po_upd on public.posts for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy po_del on public.posts for delete to authenticated using (user_id = auth.uid());
revoke update on public.posts from authenticated, anon;
grant update (caption, hashtags, privacy) on public.posts to authenticated;
revoke insert on public.posts from authenticated;
grant insert (user_id, kind, media_url, caption, hashtags, privacy) on public.posts to authenticated;

-- likes / saves
create policy lk_sel on public.likes for select to authenticated using (user_id = auth.uid());
create policy lk_ins on public.likes for insert to authenticated with check (user_id = auth.uid() and public.not_banned());
create policy lk_del on public.likes for delete to authenticated using (user_id = auth.uid());
create policy sv_sel on public.saves for select to authenticated using (user_id = auth.uid());
create policy sv_ins on public.saves for insert to authenticated with check (user_id = auth.uid() and public.not_banned());
create policy sv_del on public.saves for delete to authenticated using (user_id = auth.uid());

-- follows / blocks
create policy fo_sel on public.follows for select to authenticated using (true);
create policy fo_ins on public.follows for insert to authenticated with check (follower_id = auth.uid() and public.not_banned());
create policy fo_del on public.follows for delete to authenticated using (follower_id = auth.uid());
create policy bl_sel on public.blocks for select to authenticated using (blocker_id = auth.uid());
create policy bl_ins on public.blocks for insert to authenticated with check (blocker_id = auth.uid());
create policy bl_del on public.blocks for delete to authenticated using (blocker_id = auth.uid());

-- comments
create policy cm_sel on public.comments for select to authenticated using (exists (select 1 from posts p where p.id = post_id));
create policy cm_ins on public.comments for insert to authenticated with check (user_id = auth.uid() and public.not_banned() and exists (select 1 from posts p where p.id = post_id));
create policy cm_del on public.comments for delete to authenticated using (user_id = auth.uid() or public.has_role('admin','moderator') or exists (select 1 from posts p where p.id = post_id and p.user_id = auth.uid()));

-- messages
create policy ms_sel on public.messages for select to authenticated using (sender_id = auth.uid() or receiver_id = auth.uid());
create policy ms_ins on public.messages for insert to authenticated with check (sender_id = auth.uid() and public.not_banned() and public.can_message(sender_id, receiver_id));

-- notifications
create policy nt_sel on public.notifications for select to authenticated using (user_id = auth.uid());
create policy nt_upd on public.notifications for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
revoke update on public.notifications from authenticated;
grant update (read) on public.notifications to authenticated;

-- reports
create policy rp_ins on public.reports for insert to authenticated with check (reporter_id = auth.uid());
create policy rp_sel on public.reports for select to authenticated using (public.is_staff());

-- gifts / packages
create policy g_sel on public.gifts for select to authenticated using (active or public.is_admin());
create policy g_all on public.gifts for all to authenticated using (public.is_admin()) with check (public.is_admin());
create policy cp_sel on public.coin_packages for select to authenticated using (active or public.is_admin());
create policy cp_all on public.coin_packages for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- topups (الإنشاء والمراجعة من الدوال فقط)
create policy tu_sel on public.topup_requests for select to authenticated using (user_id = auth.uid() or public.has_role('admin','support'));
revoke insert, update, delete on public.topup_requests from authenticated, anon;

-- lives
create policy lv_sel on public.lives for select to authenticated using (true);
revoke insert, update, delete on public.lives from authenticated, anon;
create policy lvw_sel on public.live_viewers for select to authenticated using (true);
revoke insert, update, delete on public.live_viewers from authenticated, anon;
create policy lc_sel on public.live_comments for select to authenticated using (true);
create policy lc_ins on public.live_comments for insert to authenticated with check (user_id = auth.uid() and public.not_banned() and exists (select 1 from lives l where l.id = live_id and l.status = 'live'));
create policy lc_del on public.live_comments for delete to authenticated using (user_id = auth.uid() or public.has_role('admin','moderator') or exists (select 1 from lives l where l.id = live_id and l.host_id = auth.uid()));

-- gift_sends (الإنشاء من الدالة فقط)
create policy gs_sel on public.gift_sends for select to authenticated using (sender_id = auth.uid() or receiver_id = auth.uid() or live_id is not null or public.is_staff());
revoke insert, update, delete on public.gift_sends from authenticated, anon;

-- settings & audit
create policy st_sel on public.app_settings for select to anon, authenticated using (true);
revoke insert, update, delete on public.app_settings from authenticated, anon;
create policy au_sel on public.audit_log for select to authenticated using (public.is_admin());
revoke insert, update, delete on public.audit_log from authenticated, anon;

-- عرض غرف البث مع عدد المشاهدين
create view public.live_rooms with (security_invoker = true) as
select l.id, l.host_id, l.title, l.status, l.started_at, p.username, p.display_name, p.avatar_url,
  (select count(*) from live_viewers v where v.live_id = l.id and v.last_seen > now() - interval '40 seconds') as viewers
from lives l join profiles p on p.id = l.host_id;
grant select on public.live_rooms to authenticated;

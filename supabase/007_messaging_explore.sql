-- VYRO | 007_messaging_explore.sql | الرسائل (مقروء/غير مقروء/حالة الاتصال) + الاستكشاف (هاشتاجات رائجة/حسابات مقترحة)
alter table public.messages add column if not exists read_at timestamptz;

create function public.mark_read(p_peer uuid) returns void language sql security definer set search_path = public as $$
  update messages set read_at = now() where receiver_id = auth.uid() and sender_id = p_peer and read_at is null;
$$;

create function public.unread_counts() returns table(peer_id uuid, cnt bigint) language sql stable security definer set search_path = public as $$
  select sender_id, count(*) from messages where receiver_id = auth.uid() and read_at is null group by sender_id;
$$;

-- حالة الاتصال بتحترم إعدادات الخصوصية والحظر
create function public.online_map(p_ids uuid[]) returns table(user_id uuid, online boolean) language sql stable security definer set search_path = public as $$
  select u as user_id,
    (u = auth.uid() or coalesce((select pf.show_online from profile_prefs pf where pf.user_id = u), true))
      and exists (select 1 from presence p where p.user_id = u and p.last_seen > now() - interval '2 minutes')
      and not exists (select 1 from blocks b where (b.blocker_id = u and b.blocked_id = auth.uid()) or (b.blocker_id = auth.uid() and b.blocked_id = u)) as online
  from unnest(p_ids) as u;
$$;

create function public.trending_hashtags(p_limit int default 12) returns table(tag text, cnt bigint) language sql stable security definer set search_path = public as $$
  select t.tag, count(*) as cnt
  from posts p join profiles pr on pr.id = p.user_id and not pr.is_private and not pr.banned
  cross join lateral unnest(p.hashtags) as t(tag)
  where p.status = 'active' and p.privacy = 'public' and p.created_at > now() - interval '7 days'
  group by t.tag order by cnt desc, t.tag limit least(greatest(p_limit, 1), 30);
$$;

create function public.suggested_users(p_limit int default 12) returns table(id uuid, username text, display_name text, avatar_url text, verified boolean, followers bigint)
language sql stable security definer set search_path = public as $$
  select pr.id, pr.username, pr.display_name, pr.avatar_url, pr.verified, (select count(*) from follows f where f.followee_id = pr.id) as followers
  from profiles pr
  where auth.uid() is not null and pr.id <> auth.uid() and not pr.banned
    and not exists (select 1 from follows f where f.follower_id = auth.uid() and f.followee_id = pr.id)
    and not exists (select 1 from blocks b where (b.blocker_id = pr.id and b.blocked_id = auth.uid()) or (b.blocker_id = auth.uid() and b.blocked_id = pr.id))
  order by followers desc, pr.created_at desc
  limit least(greatest(p_limit, 1), 30);
$$;

grant execute on function public.mark_read(uuid) to authenticated;
grant execute on function public.unread_counts() to authenticated;
grant execute on function public.online_map(uuid[]) to authenticated;
grant execute on function public.trending_hashtags(int) to authenticated;
grant execute on function public.suggested_users(int) to authenticated;

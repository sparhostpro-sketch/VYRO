-- VYRO | 005_upgrade.sql | تحديث: القصص + غلاف الفيديو + الموقع + سنة الميلاد لحسابات الدخول الاجتماعي
alter table public.profiles add column if not exists website text;
alter table public.posts add column if not exists thumb_url text;

grant update (display_name, avatar_url, cover_url, bio, is_private, dm_policy, username, website) on public.profiles to authenticated;
revoke insert on public.posts from authenticated;
grant insert (user_id, kind, media_url, thumb_url, caption, hashtags, privacy) on public.posts to authenticated;

create table public.stories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('image','video')),
  media_url text not null,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default now() + interval '24 hours'
);
create index on public.stories(user_id, created_at desc);
alter table public.stories enable row level security;

create policy sty_sel on public.stories for select to authenticated using (
  expires_at > now() and (
    user_id = auth.uid() or public.is_staff() or (
      not exists (select 1 from blocks b where (b.blocker_id = stories.user_id and b.blocked_id = auth.uid()) or (b.blocker_id = auth.uid() and b.blocked_id = stories.user_id))
      and (not (select pr.is_private from profiles pr where pr.id = stories.user_id)
           or exists (select 1 from follows f where f.follower_id = auth.uid() and f.followee_id = stories.user_id)))));
create policy sty_ins on public.stories for insert to authenticated with check (user_id = auth.uid() and public.not_banned());
create policy sty_del on public.stories for delete to authenticated using (user_id = auth.uid() or public.has_role('admin','moderator'));
revoke insert, update on public.stories from authenticated, anon;
grant insert (user_id, kind, media_url) on public.stories to authenticated;

-- سنة الميلاد تتحط مرة واحدة بس (لحسابات Google/Facebook/Apple/الهاتف)
create function public.set_birth_year(p_year int) returns void language plpgsql security definer set search_path = public as $$
begin
  if p_year < 1930 or p_year > extract(year from now())::int then raise exception 'bad_year'; end if;
  update profiles set birth_year = p_year where id = auth.uid() and birth_year is null;
end $$;
grant execute on function public.set_birth_year(int) to authenticated;

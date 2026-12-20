# VYRO v2

تطبيق أندرويد (Kotlin + Compose) + Supabase + لوحة إدارة ويب (docs/index.html).

## ترتيب التشغيل
1. Supabase > SQL Editor: ملفات `supabase/001` … `005` بالترتيب (005 هو تحديث v2).
2. للبث الحقيقي: انشر الدالة `supabase/functions/livekit-token` وأضف أسرارها (LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET).
3. للدخول بـ Google/Facebook/Apple: فعّل المزوّد في Supabase وأضف `vyro://auth-callback` في Redirect URLs.
4. GitHub Secrets: SUPABASE_URL و SUPABASE_ANON_KEY، وبعدها Actions > Build VYRO APK.

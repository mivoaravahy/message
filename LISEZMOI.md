# Fametrahana (Supabase + GitHub Pages)

1. **Supabase**: mamorona project vaovao.
2. SQL Editor -> apetaho ny `schema.sql` -> Run.
3. Authentication -> Providers -> Email -> **vonoy "Confirm email"** (satria laharana no ampiasaina, tsy e-mail tena izy).
4. Project Settings -> API: adikao ny **Project URL** sy ny **anon public key**, apetaho eo an-tampon'ny `<script>` ao amin'ny `index.html`
   (SUPABASE_URL sy SUPABASE_ANON_KEY). Azo apetraka ao amin'ny GitHub ny anon key (natao ho hita ny azy; ny RLS no miaro).
5. **GitHub**: apetraho ao amin'ny repo ny `index.html` (+ `schema.sql`), avy eo Settings -> Pages -> Deploy from branch.

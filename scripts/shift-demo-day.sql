-- Intentionally a no-op. The seeder now lays bookings out from 7 days back to
-- 13 days ahead, including today, so there is nothing to shift. Shifting
-- tomorrow's rows onto today would also collide with today's bookings on the
-- room exclusion constraint. reset-demo.sh still requires and runs this file.
SELECT 1;

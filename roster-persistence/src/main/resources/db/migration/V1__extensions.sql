-- btree_gist lets exclusion constraints combine equality on uuid with range overlap (PRD 7, 8).
-- gen_random_uuid() is built into PostgreSQL 13+, so pgcrypto is not needed.
CREATE EXTENSION IF NOT EXISTS btree_gist;

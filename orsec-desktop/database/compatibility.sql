-- Correct nullable person/substitute checks on an already installed copy of the supplied schema.
DO $$
DECLARE c record;
BEGIN
 FOR c IN SELECT conname,conrelid::regclass AS tbl FROM pg_constraint
 WHERE conrelid IN ('orsec.message_recipients'::regclass,'orsec.measure_responsibilities'::regclass)
   AND contype='c' AND pg_get_constraintdef(oid) LIKE '%IS DISTINCT FROM%personnel_id%' LOOP
  EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I',c.tbl,c.conname);
  IF c.tbl='orsec.message_recipients'::regclass THEN
   EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I CHECK (personnel_id IS NULL OR substitute_personnel_id IS NULL OR personnel_id <> substitute_personnel_id)',c.tbl,c.conname);
  ELSE
   EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I CHECK (lead_personnel_id IS NULL OR substitute_personnel_id IS NULL OR lead_personnel_id <> substitute_personnel_id)',c.tbl,c.conname);
  END IF;
 END LOOP;
END $$;

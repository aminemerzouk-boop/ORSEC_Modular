-- Read-only queries after loading the presentation profile on PC07.
SELECT count(*) AS teams FROM orsec.teams;
SELECT count(*) AS personnel FROM orsec.personnel;
SELECT count(*) AS resources FROM orsec.resources;
SELECT count(*) AS anonymous_cases FROM orsec.victims;
SELECT count(*) AS phase_responsibilities FROM orsec.measure_responsibilities;
SELECT m.title, t.name AS team, count(a.victim_id) AS assigned_cases
FROM orsec.case_assignments a
JOIN orsec.missions m USING(mission_id)
JOIN orsec.teams t USING(team_id)
WHERE a.status='assigned'
GROUP BY m.title,t.name ORDER BY m.title,t.name;
SELECT * FROM orsec.v_shelter_availability;
SELECT * FROM orsec.v_resource_availability;
SELECT kind,count(*) FROM orsec.v_desktop_records GROUP BY kind ORDER BY kind;

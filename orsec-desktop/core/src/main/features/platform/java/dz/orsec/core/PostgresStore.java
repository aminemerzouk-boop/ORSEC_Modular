package dz.orsec.core;

import com.google.gson.Gson;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** PostgreSQL transaction boundary for the prototype state and its relational reporting model. */
final class PostgresStore {
    private static final Gson JSON=new Gson();
    private final Properties config;
    private final String profile;
    private long generation=-1;

    private PostgresStore(Properties config){
        this.config=config;
        profile=config.getProperty("profile",AppPaths.fire()?"historical-demo":Boolean.getBoolean("orsec.dataset")?"presentation-s7":"tichy");
    }

    static Properties configuration()throws IOException{
        Properties p=new Properties();
        Path path=Path.of(System.getProperty("orsec.db.config","database.properties"));
        if(Files.isRegularFile(path))try(InputStream in=Files.newInputStream(path)){p.load(in);}
        for(String key:List.of("url","user","password")){
            String value=System.getProperty("orsec.db."+key,System.getenv("ORSEC_DB_"+key.toUpperCase(Locale.ROOT)));
            if(value!=null)p.setProperty(key,value);
        }
        String generic=System.getProperty("orsec.db.profile");
        if(generic!=null)p.setProperty("profile",generic);
        return p;
    }

    static PostgresStore configured()throws IOException{
        Properties p=configuration();
        return p.getProperty("url","").isBlank()?null:new PostgresStore(p);
    }

    private Connection connect()throws SQLException{
        Properties connection=new Properties();
        connection.setProperty("user",config.getProperty("user","postgres"));
        connection.setProperty("password",config.getProperty("password",""));
        connection.setProperty("connectTimeout","5");
        connection.setProperty("socketTimeout","20");
        return DriverManager.getConnection(config.getProperty("url"),connection);
    }

    private void ensure(Connection c)throws SQLException{
        try(Statement q=c.createStatement()){
            q.execute("SELECT module_id FROM orsec.modules LIMIT 1");
            try(InputStream in=PostgresStore.class.getResourceAsStream("database/compatibility.sql")){
                q.execute(new String(Objects.requireNonNull(in).readAllBytes(),StandardCharsets.UTF_8));
            }catch(IOException e){throw new SQLException(e);}
            q.execute("""
                CREATE TABLE IF NOT EXISTS orsec.desktop_snapshots(
                    profile text PRIMARY KEY, generation bigint NOT NULL, revision bigint NOT NULL,
                    payload bytea NOT NULL, updated_at timestamptz NOT NULL DEFAULT now())
                """);
            q.execute("""
                CREATE TABLE IF NOT EXISTS orsec.desktop_records(
                    profile text NOT NULL REFERENCES orsec.desktop_snapshots(profile),
                    desktop_id text NOT NULL, kind text NOT NULL, record_version integer NOT NULL,
                    record_json jsonb NOT NULL, PRIMARY KEY(profile,desktop_id))
                """);
            q.execute("""
                CREATE TABLE IF NOT EXISTS orsec.case_assignments(
                    assignment_id uuid PRIMARY KEY, mission_id uuid NOT NULL REFERENCES orsec.missions,
                    victim_id uuid NOT NULL REFERENCES orsec.victims, team_id uuid REFERENCES orsec.teams,
                    status text NOT NULL CHECK(status IN ('assigned','released')), UNIQUE(mission_id,victim_id))
                """);
            q.execute("""
                CREATE OR REPLACE VIEW orsec.v_desktop_records AS
                SELECT profile,desktop_id,kind,record_version,record_json->>'title' AS title,
                    record_json->>'status' AS status,record_json->'fields' AS fields
                FROM orsec.desktop_records
                """);
        }
    }

    State load(State initial)throws Exception{
        try(Connection c=connect()){
            c.setAutoCommit(false);
            ensure(c);
            try(PreparedStatement q=c.prepareStatement("SELECT generation,payload FROM orsec.desktop_snapshots WHERE profile=?")){
                q.setString(1,profile);
                try(ResultSet rs=q.executeQuery()){
                    if(rs.next()){generation=rs.getLong(1);State state=Codec.state(rs.getBytes(2));c.commit();return state;}
                }
            }
            c.commit();
        }
        save(initial);
        return initial;
    }

    void save(State state)throws IOException{
        try(Connection c=connect()){
            c.setAutoCommit(false);
            try{
                // A second PC07 cannot overwrite a newer snapshot with an older in-memory state.
                try(PreparedStatement q=c.prepareStatement("SELECT pg_advisory_xact_lock(hashtext(?))")){
                    q.setString(1,"orsec-desktop-"+profile);q.execute();
                }
                long actual=-1;
                try(PreparedStatement q=c.prepareStatement("SELECT generation FROM orsec.desktop_snapshots WHERE profile=? FOR UPDATE")){
                    q.setString(1,profile);
                    try(ResultSet rs=q.executeQuery()){if(rs.next())actual=rs.getLong(1);}
                }
                if(actual!=generation)throw new SQLException("Un autre serveur a modifié les données. Redémarrez PC07.");
                Map<String,String> previous=new HashMap<>();
                try(PreparedStatement q=c.prepareStatement("SELECT desktop_id,record_json::text FROM orsec.desktop_records WHERE profile=?")){
                    q.setString(1,profile);
                    try(ResultSet rs=q.executeQuery()){while(rs.next())previous.put(rs.getString(1),rs.getString(2));}
                }
                upsert(c,"desktop_snapshots","profile",profile,"generation",actual+1,"revision",state.revision,"payload",Codec.state(state));
                Set<String> present=new HashSet<>();
                List<Record> changed=new ArrayList<>();
                for(Record r:state.records.values()){
                    String data=JSON.toJson(r);present.add(r.id);
                    String old=previous.get(r.id);
                    if(old!=null&&com.google.gson.JsonParser.parseString(old).equals(com.google.gson.JsonParser.parseString(data)))continue;
                    changed.add(r);
                    try(PreparedStatement q=c.prepareStatement("""
                        INSERT INTO orsec.desktop_records VALUES(?,?,?,?,?::jsonb)
                        ON CONFLICT(profile,desktop_id) DO UPDATE SET kind=excluded.kind,
                            record_version=excluded.record_version,record_json=excluded.record_json
                        """)){
                        q.setString(1,profile);q.setString(2,r.id);q.setString(3,r.kind);q.setInt(4,r.version);q.setString(5,data);q.executeUpdate();
                    }
                }
                if(!present.containsAll(previous.keySet()))throw new SQLException("La remise à zéro PostgreSQL exige un profil distinct.");
                new PostgresProjection(c,profile).project(state,changed);
                c.commit();
                generation=actual+1;
            }catch(Exception e){c.rollback();throw e;}
        }catch(Exception e){throw new IOException("Transaction PostgreSQL annulée : "+e.getMessage(),e);}
    }

    static UUID id(String key){return UUID.nameUUIDFromBytes(("ORSEC-DESKTOP|"+key).getBytes(StandardCharsets.UTF_8));}

    static void upsert(Connection c,String table,String primary,Object id,Object... fields)throws SQLException{
        StringJoiner names=new StringJoiner(","),values=new StringJoiner(","),updates=new StringJoiner(",");
        names.add(primary);values.add("?");
        for(int i=0;i<fields.length;i+=2){
            String name=(String)fields[i];names.add(name);values.add("?");updates.add(name+"=excluded."+name);
        }
        String sql="INSERT INTO orsec."+table+"("+names+") VALUES("+values+") ON CONFLICT("+primary+") "
            +(fields.length==0?"DO NOTHING":"DO UPDATE SET "+updates);
        try(PreparedStatement q=c.prepareStatement(sql)){
            q.setObject(1,id);
            for(int i=1;i<fields.length;i+=2)q.setObject((i+3)/2,fields[i]);
            q.executeUpdate();
        }
    }

    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("seed")){
            System.setProperty("orsec.dataset","true");
            TichyPlan.check(configured()!=null,"Renseignez database.properties.");
            ServerEngine engine=new ServerEngine(AppPaths.data().resolve("server/state.bin"));
            System.out.println(engine.storage()+" · "+engine.snapshot().records.size()+" dossiers de démonstration disponibles.");
            for(String kind:Domain.KINDS){
                int count=engine.snapshot().byKind(kind).size();
                if(count>0)System.out.println(kind+" · "+count);
            }
            return;
        }
        PostgresStore store=configured();
        if(store==null)throw new IllegalArgumentException("Renseignez database.properties ou ORSEC_DB_URL.");
        try(Connection c=store.connect()){
            try(Statement q=c.createStatement()){
                if(args.length>0&&args[0].equals("init")){
                    try(ResultSet r=q.executeQuery("SELECT to_regclass('orsec.modules') IS NOT NULL")){
                        r.next();if(r.getBoolean(1))throw new IllegalStateException("Le schéma existe déjà. Initialisation interrompue.");
                    }
                    try(InputStream in=PostgresStore.class.getResourceAsStream("database/schema.sql")){
                        q.execute(new String(Objects.requireNonNull(in).readAllBytes(),StandardCharsets.UTF_8));
                    }
                }
                store.ensure(c);
                System.out.println("PostgreSQL prêt · "+c.getMetaData().getDatabaseProductVersion().split("\n")[0]);
            }
        }
    }
}

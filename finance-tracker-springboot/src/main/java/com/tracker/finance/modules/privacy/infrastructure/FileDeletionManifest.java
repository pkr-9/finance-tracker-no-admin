package com.tracker.finance.modules.privacy.infrastructure;

import com.tracker.finance.modules.privacy.application.DeletionManifest;
import com.tracker.finance.modules.privacy.domain.PrivacyDates;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import tools.jackson.databind.json.JsonMapper;

/** A separately mounted durable filesystem, excluded from database snapshots. No financial/contact data. */
public final class FileDeletionManifest implements DeletionManifest {
    private final Path root; private final ObjectCipher cipher; private final JsonMapper json;
    public FileDeletionManifest(Path root,ObjectCipher cipher,JsonMapper json){this.root=root.toAbsolutePath().normalize();this.cipher=cipher;this.json=json;}
    private void ready()throws IOException{
        if(Files.isSymbolicLink(root)||!Files.isDirectory(root)||!Files.isRegularFile(root.resolve("manifest-v1"))
            ||Files.isSymbolicLink(root.resolve("manifest-v1"))||Files.isSymbolicLink(root.resolve(".lock"))
            ||!Set.of("finance-deletion-manifest-v1","finance-deletion-manifest-v1:NEW").contains(Files.readString(root.resolve("manifest-v1")).strip()))throw new IOException("Independent manifest unavailable");
    }
    private synchronized <T> T locked(Supplier<T> work){
        try{ready();try(var channel=FileChannel.open(root.resolve(".lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);var lock=channel.tryLock()){
            if(lock==null)throw new IllegalStateException("Manifest is busy");ensureCatalog();return work.get();
        }}catch(IOException ex){throw new IllegalStateException("Independent deletion manifest unavailable");}
    }
    private void ensureCatalog()throws IOException{
        Path catalog=root.resolve("catalog-v1");
        if(!Files.exists(catalog)){
            if(!Files.readString(root.resolve("manifest-v1")).strip().endsWith(":NEW"))throw new IOException("Manifest catalog unavailable");
            try(var entries=Files.list(root)){if(entries.anyMatch(p->p.toString().endsWith(".entry")))throw new IOException("Cannot initialize existing records");}
            saveCatalog(new TreeSet<>());
        }
        for(String file:catalog())if(!Files.isRegularFile(root.resolve(file)))throw new IOException("Manifest record missing");
        if(Files.readString(root.resolve("manifest-v1")).strip().endsWith(":NEW"))Files.writeString(root.resolve("manifest-v1"),"finance-deletion-manifest-v1");
    }
    private SortedSet<String> catalog(){
        try{
            Path file=root.resolve("catalog-v1");if(Files.isSymbolicLink(file)||Files.size(file)>2_000_000)throw new IOException();
            String[] parts=Files.readString(file).split("\\n",2);byte[] plain=cipher.decrypt(parts[0],"deletion-catalog-v1",Base64.getDecoder().decode(parts[1]));
            try{var names=new TreeSet<>(List.of(json.readValue(plain,String[].class)));if(names.size()>10000||names.stream().anyMatch(n->!n.matches("(USER|WORKSPACE)-[0-9a-f-]{36}\\.entry")))throw new IOException();return names;}
            finally{Arrays.fill(plain,(byte)0);}
        }catch(Exception ex){throw new IllegalStateException("Deletion catalog verification failed");}
    }
    private void saveCatalog(SortedSet<String> names)throws IOException{
        byte[] plain=json.writeValueAsBytes(names);byte[] bytes;
        try{bytes=(cipher.activeVersion()+"\n"+Base64.getEncoder().encodeToString(cipher.encrypt(cipher.activeVersion(),"deletion-catalog-v1",plain))).getBytes(StandardCharsets.UTF_8);}finally{Arrays.fill(plain,(byte)0);}
        Path temporary=root.resolve(".catalog-"+UUID.randomUUID());
        try{try(var out=FileChannel.open(temporary,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ByteBuffer buffer=ByteBuffer.wrap(bytes);while(buffer.hasRemaining())out.write(buffer);out.force(true);}
            Files.move(temporary,root.resolve("catalog-v1"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            if(!System.getProperty("os.name").startsWith("Windows"))try(var dir=FileChannel.open(root,StandardOpenOption.READ)){dir.force(true);}
        }finally{Files.deleteIfExists(temporary);}
    }
    private Path path(Entry entry){if(!Set.of("USER","WORKSPACE").contains(entry.kind()))throw new IllegalArgumentException("Invalid manifest kind");return root.resolve(entry.kind()+"-"+entry.subject()+".entry");}
    private Entry read(Path file){
        try{
            if(Files.isSymbolicLink(file)||Files.size(file)>8192)throw new IOException();
            String[] parts=Files.readString(file).split("\n",2);if(parts.length!=2)throw new IOException();
            byte[] plain=cipher.decrypt(parts[0],"deletion-manifest:"+file.getFileName(),Base64.getDecoder().decode(parts[1]));
            try{Entry value=json.readValue(plain,Entry.class);if(!path(value).equals(file)||value.request()==null||value.requestedAt()==null||value.purgeDueAt()==null||value.readableUntil()==null||value.subject()==null)throw new IOException();return value;}
            finally{Arrays.fill(plain,(byte)0);}
        }catch(Exception ex){throw new IllegalStateException("Deletion manifest verification failed");}
    }
    public Entry record(Entry supplied){return locked(()->{
        Path file=path(supplied);Entry value=supplied;var known=catalog();
        if(!known.contains(file.getFileName().toString())&&known.size()>=10000)throw new IllegalStateException("Manifest capacity requires operator review");
        if(supplied.request()==null||supplied.subject()==null||supplied.requestedAt()==null||supplied.readableUntil()==null||supplied.purgeDueAt()==null)throw new IllegalArgumentException("Incomplete manifest entry");
        if(Files.exists(file)){Entry previous=read(file);if(!previous.request().equals(supplied.request()))throw new IllegalStateException("Manifest request mismatch");
            if(previous.completedAt()!=null||supplied.completedAt()==null){
                if(known.add(file.getFileName().toString()))try{saveCatalog(known);}catch(IOException ex){throw new IllegalStateException("Deletion catalog write failed");}return previous;
            }
            value=new Entry(previous.subject(),previous.request(),previous.kind(),previous.requestedAt(),previous.readableUntil(),previous.purgeDueAt(),supplied.completedAt());
        }
        Path temporary=root.resolve(".pending-"+UUID.randomUUID());
        try{
            byte[] plain=json.writeValueAsBytes(value);byte[] encrypted;
            try{encrypted=cipher.encrypt(cipher.activeVersion(),"deletion-manifest:"+file.getFileName(),plain);}finally{Arrays.fill(plain,(byte)0);}
            byte[] bytes=(cipher.activeVersion()+"\n"+Base64.getEncoder().encodeToString(encrypted)).getBytes(StandardCharsets.UTF_8);
            try(var out=FileChannel.open(temporary,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ByteBuffer buffer=ByteBuffer.wrap(bytes);while(buffer.hasRemaining())out.write(buffer);out.force(true);}
            Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            // Directory fsync is supported by the production Linux filesystem; Windows rejects opening a directory.
            if(!System.getProperty("os.name").startsWith("Windows"))try(var directory=FileChannel.open(root,StandardOpenOption.READ)){directory.force(true);}
            Entry checked=read(file);if(!checked.equals(value))throw new IOException();var names=catalog();names.add(file.getFileName().toString());saveCatalog(names);return checked;
        }catch(IOException ex){throw new IllegalStateException("Deletion manifest durable write failed");}
        finally{try{Files.deleteIfExists(temporary);}catch(IOException ignored){/* Uncommitted encrypted fragment is excluded from entries and reclaimed by maintenance. */}}
    });}
    public List<Entry> entries(){return locked(()->{
        try(var files=Files.list(root)){
            var paths=files.filter(p->p.getFileName().toString().endsWith(".entry")).sorted().limit(10001).toList();
            if(paths.size()>10000)throw new IllegalStateException("Manifest capacity requires operator review");return paths.stream().map(this::read).toList();
        }catch(IOException ex){throw new IllegalStateException("Deletion manifest listing failed");}
    });}
    public void expire(Instant now){locked(()->{
        try(var files=Files.list(root)){
            var expired=files.filter(p->p.getFileName().toString().endsWith(".entry")).filter(p->PrivacyDates.manifestExpired(read(p).completedAt(),now)).limit(100).toList();
            var names=catalog();for(Path file:expired)names.remove(file.getFileName().toString());saveCatalog(names);
            for(Path file:expired)Files.delete(file);
            try(var fragments=Files.list(root)){
                for(Path file:fragments.filter(p->p.getFileName().toString().matches("\\.(pending|catalog)-[0-9a-f-]{36}")).limit(100).toList())
                    if(!Files.isSymbolicLink(file)&&Files.isRegularFile(file)&&Files.getLastModifiedTime(file).toInstant().isBefore(now.minusSeconds(86400)))Files.delete(file);
            }
        }catch(IOException ex){throw new IllegalStateException("Deletion manifest expiry failed");}return null;
    });}
}

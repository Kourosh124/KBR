package com.rechnung.mobile
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import com.getcapacitor.*
import com.getcapacitor.annotation.CapacitorPlugin
import java.io.ByteArrayOutputStream
import java.util.UUID

@CapacitorPlugin(name="RechnungFolder")
class RechnungFolderPlugin: Plugin() {
 private val prefs by lazy { context.getSharedPreferences("rechnung_saf",0) }
 @PluginMethod fun pickFolder(call:PluginCall) {
  val i=Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
   addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
  }
  startActivityForResult(call,i,"picked")
 }
 @ActivityCallback private fun picked(r:ActivityResult,call:PluginCall) {
  val u=r.data?.data
  if(r.resultCode!=android.app.Activity.RESULT_OK||u==null){call.reject("Cancelled","USER_CANCELLED");return}
  val flags=(r.data?.flags ?: 0) and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
  try { context.contentResolver.takePersistableUriPermission(u,flags) } catch(e:Exception){call.reject(e.message);return}
  val id=UUID.randomUUID().toString();prefs.edit().putString(id,u.toString()).apply()
  val o=JSObject();o.put("treeId",id);o.put("name",name(u));call.resolve(o)
 }
 @PluginMethod fun hasFolder(c:PluginCall){val id=c.getString("treeId")?: "";val u=uri(id);val ok=u!=null&&context.contentResolver.persistedUriPermissions.any{it.uri==u&&it.isReadPermission&&it.isWritePermission};val o=JSObject();o.put("granted",ok);c.resolve(o)}
 @PluginMethod fun forgetFolder(c:PluginCall){val id=c.getString("treeId")?: "";uri(id)?.let{try{context.contentResolver.releasePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}catch(_:Exception){}};prefs.edit().remove(id).apply();c.resolve()}
 private fun uri(id:String)=prefs.getString(id,null)?.let(Uri::parse)
 private fun tree(c:PluginCall):Uri {val id=c.getString("treeId")?:throw Exception("treeId required");val u=uri(id)?:throw SecurityException("Folder not selected");if(context.contentResolver.persistedUriPermissions.none{it.uri==u&&it.isReadPermission&&it.isWritePermission})throw SecurityException("Folder permission expired");return u}
 private fun parts(p:String)=p.split('/').filter{it.isNotBlank()}.also{if(it.any{x->x==".."||x=="."||x.contains('\u0000')})throw IllegalArgumentException("Invalid path")}
 private fun children(t:Uri,p:Uri):List<Triple<String,String,Uri>> {val q=DocumentsContract.buildChildDocumentsUriUsingTree(t,DocumentsContract.getDocumentId(p));val out=mutableListOf<Triple<String,String,Uri>>();context.contentResolver.query(q,arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE),null,null,null)?.use{while(it.moveToNext()){val id=it.getString(0);out.add(Triple(it.getString(1),it.getString(2),DocumentsContract.buildDocumentUriUsingTree(t,id)))}};return out}
 private fun resolve(t:Uri,path:String,create:Boolean=false):Uri {var u=DocumentsContract.buildDocumentUriUsingTree(t,DocumentsContract.getTreeDocumentId(t));for(n in parts(path)){var x=children(t,u).firstOrNull{it.first==n};if(x==null&&create){val v=DocumentsContract.createDocument(context.contentResolver,u,DocumentsContract.Document.MIME_TYPE_DIR,n)?:throw Exception("Cannot create folder");x=Triple(n,DocumentsContract.Document.MIME_TYPE_DIR,v)};u=x?.third?:throw java.io.FileNotFoundException(path)};return u}
 private fun name(u:Uri):String {val d=DocumentsContract.buildDocumentUriUsingTree(u,DocumentsContract.getTreeDocumentId(u));return context.contentResolver.query(d,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else "Folder"}?:"Folder"}
 private fun run(c:PluginCall,fn:(Uri)->JSObject){try{c.resolve(fn(tree(c)))}catch(e:Exception){c.reject(e.message?:"Storage error",if(e is SecurityException)"FOLDER_PERMISSION_DENIED" else if(e is java.io.FileNotFoundException)"NOT_FOUND" else "FOLDER_IO_ERROR",e)}}
 @PluginMethod fun listChildren(c:PluginCall)=run(c){t->val p=c.getString("path")?:"";val arr=JSArray();children(t,resolve(t,p)).forEach{x->val o=JSObject();o.put("name",x.first);o.put("kind",if(x.second==DocumentsContract.Document.MIME_TYPE_DIR)"directory" else "file");o.put("mimeType",x.second);arr.put(o)};JSObject().put("entries",arr)}
 @PluginMethod fun readFile(c:PluginCall)=run(c){t->val p=c.getString("path")?:throw Exception("path required");val u=resolve(t,p);val b=context.contentResolver.openInputStream(u)!!.use{it.readBytes()};JSObject().put("data",Base64.encodeToString(b,Base64.NO_WRAP)).put("mimeType",context.contentResolver.getType(u)?:"application/octet-stream")}
 @PluginMethod fun writeFile(c:PluginCall)=run(c){t->val p=c.getString("path")?:throw Exception("path required");val a=parts(p);val n=a.removeAt(a.lastIndex);val par=resolve(t,a.joinToString("/"),true);val old=children(t,par).firstOrNull{it.first==n};val mime=c.getString("mimeType")?:when(n.substringAfterLast('.',"").lowercase()){"pdf"->"application/pdf";"json"->"application/json";"png"->"image/png";else->"application/octet-stream"};val u=old?.third?:DocumentsContract.createDocument(context.contentResolver,par,mime,n)?:throw Exception("Create failed");val bytes=Base64.decode(c.getString("data")?:"",Base64.DEFAULT);context.contentResolver.openOutputStream(u,"wt")!!.use{it.write(bytes)};JSObject().put("written",bytes.size)}
 @PluginMethod fun createDirectory(c:PluginCall)=run(c){t->JSObject().put("created",resolve(t,c.getString("path")?:throw Exception("path required"),true).toString())}
 @PluginMethod fun deleteEntry(c:PluginCall)=run(c){t->val u=resolve(t,c.getString("path")?:throw Exception("path required"));if(context.contentResolver.getType(u)==DocumentsContract.Document.MIME_TYPE_DIR){val kids=children(t,u);if(kids.isNotEmpty()&&c.getBoolean("recursive",false)!=true)throw Exception("Directory not empty");kids.forEach{DocumentsContract.deleteDocument(context.contentResolver,it.third)}};JSObject().put("deleted",DocumentsContract.deleteDocument(context.contentResolver,u))}
}
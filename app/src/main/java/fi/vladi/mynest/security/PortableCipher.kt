package fi.vladi.mynest.security

import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal const val KDF_ROUNDS=600_000
private const val FRAME=65536
private const val MAX_FRAMES=131072
private val MAGIC="MYNESTB1".toByteArray(Charsets.US_ASCII)
internal fun deriveSecret(password:CharArray,salt:ByteArray,rounds:Int=KDF_ROUNDS):ByteArray {
 val spec=PBEKeySpec(password,salt,rounds,256)
 return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
}
internal fun backupPasswordValid(password:CharArray)=password.size in 12..256
private fun header(salt:ByteArray,prefix:ByteArray)=ByteBuffer.allocate(36).put(MAGIC).putInt(KDF_ROUNDS).put(salt).put(prefix).array()
private fun crypt(mode:Int,key:ByteArray,h:ByteArray,index:Int,size:Int,data:ByteArray):ByteArray{
 val nonce=ByteBuffer.allocate(12).put(h.copyOfRange(28,36)).putInt(index).array()
 val cipher=Cipher.getInstance("AES/GCM/NoPadding")
 cipher.init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
 cipher.updateAAD(h);cipher.updateAAD(ByteBuffer.allocate(8).putInt(index).putInt(size).array())
 return cipher.doFinal(data)
}
/** Authenticated frames bound to header, order and length; a mandatory authenticated empty
 * terminal frame detects truncation even at a valid frame boundary. No plaintext temporary file. */
internal fun writePortable(output:OutputStream,password:CharArray,write:(DataOutputStream)->Unit){
 require(backupPasswordValid(password))
 val rng=SecureRandom();val salt=ByteArray(16).also(rng::nextBytes);val prefix=ByteArray(8).also(rng::nextBytes)
 val h=header(salt,prefix);val key=deriveSecret(password,salt)
 val dest=DataOutputStream(output);val buffer=ByteArray(FRAME);var used=0;var index=0
 fun emit(size:Int){
  require(index<MAX_FRAMES)
  val plain=buffer.copyOf(size)
  try{val encrypted=crypt(Cipher.ENCRYPT_MODE,key,h,index++,size,plain);dest.writeInt(size);dest.write(encrypted)}finally{plain.fill(0)}
 }
 val frames=object:OutputStream(){
  override fun write(b:Int){buffer[used++]=b.toByte();if(used==FRAME){emit(used);used=0}}
  override fun write(b:ByteArray,off:Int,len:Int){
   var p=off;var left=len
   while(left>0){val n=minOf(FRAME-used,left);b.copyInto(buffer,used,p,p+n);used+=n;p+=n;left-=n;if(used==FRAME){emit(used);used=0}}
  }
 }
 try{dest.write(h);write(DataOutputStream(frames));if(used>0)emit(used);emit(0);dest.flush()}finally{key.fill(0);buffer.fill(0)}
}
internal fun <T> readPortable(input:InputStream,password:CharArray,read:(DataInputStream)->T):T{
 require(backupPasswordValid(password))
 val src=DataInputStream(input);val h=ByteArray(36);src.readFully(h)
 require(h.copyOfRange(0,8).contentEquals(MAGIC)&&ByteBuffer.wrap(h,8,4).int==KDF_ROUNDS)
 val key=deriveSecret(password,h.copyOfRange(12,28))
 var buffer=ByteArray(0);var pos=0;var index=0;var ended=false
 fun more():Boolean{
  if(pos<buffer.size)return true
  if(ended)return false
  require(index<MAX_FRAMES)
  val size=src.readInt();require(size in 0..FRAME)
  val encrypted=ByteArray(size+16);src.readFully(encrypted)
  buffer.fill(0);buffer=crypt(Cipher.DECRYPT_MODE,key,h,index++,size,encrypted);pos=0
  require(buffer.size==size)
  if(size==0){require(src.read()==-1);ended=true;return false}
  return true
 }
 val frames=object:InputStream(){
  override fun read():Int=if(more())buffer[pos++].toInt() and 255 else -1
  override fun read(b:ByteArray,off:Int,len:Int):Int{
   if(len==0)return 0
   if(!more())return -1
   val n=minOf(len,buffer.size-pos);buffer.copyInto(b,off,pos,pos+n);pos+=n;return n
  }
 }
 try{val data=DataInputStream(frames);val result=read(data);require(data.read()==-1&&ended);return result}finally{key.fill(0);buffer.fill(0)}
}

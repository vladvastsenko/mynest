package fi.vladi.mynest.core

import fi.vladi.mynest.data.*
import org.junit.Assert.*
import org.junit.Test

class LargeDocumentTest{
 @Test fun exactLimitAndOverflow(){
  assertEquals(104857600,MAX_DOCUMENT_BYTES)
  assertEquals(MAX_DOCUMENT_BYTES.toLong(),checkedDocumentSize(MAX_DOCUMENT_BYTES.toLong()-1,1))
  assertTrue(runCatching{checkedDocumentSize(MAX_DOCUMENT_BYTES.toLong(),1)}.isFailure)
  assertTrue(runCatching{checkedDocumentSize(-1,1)}.isFailure)
 }
 @Test fun randomAccessAcrossBlocksAt100MiB(){
  val loaded=mutableListOf<Int>()
  val size=MAX_DOCUMENT_BYTES.toLong()
  DocumentChunkReader(size){index->
   loaded.add(index)
   ByteArray(CHUNK_BYTES){((index+it)%251).toByte()}
  }.use{reader->
   val b=ByteArray(20)
   assertEquals(20,reader.readAt(CHUNK_BYTES.toLong()-5,b,0,20))
   assertEquals((CHUNK_BYTES-5)%251,b[0].toInt() and 255)
   assertEquals(1,b[5].toInt() and 255)
   assertEquals(2,loaded.size)
   assertEquals(3,reader.readAt(size-3,b,0,b.size))
   assertEquals(0,reader.readAt(size,b,0,b.size))
   assertEquals(799,loaded.last())
   assertEquals(3,loaded.size)
  }
 }
 @Test fun partialLastChunkAndStreamPosition(){
  val size=CHUNK_BYTES.toLong()+3
  DocumentChunkReader(size){index->if(index==0)ByteArray(CHUNK_BYTES){7}else byteArrayOf(8,9,10)}.stream().use{stream->
   assertEquals(CHUNK_BYTES.toLong()-1,stream.skip(CHUNK_BYTES.toLong()-1))
   stream.mark(10)
   assertEquals(7,stream.read());assertEquals(8,stream.read())
   stream.reset();assertEquals(7,stream.read())
   assertEquals(8,stream.read());assertEquals(9,stream.read());assertEquals(10,stream.read());assertEquals(-1,stream.read())
  }
 }
 @Test fun malformedChunkIsRejected(){
  DocumentChunkReader(4){byteArrayOf(1)}.use{reader->
   assertTrue(runCatching{reader.readAt(0,ByteArray(4),0,4)}.isFailure)
  }
 }
}

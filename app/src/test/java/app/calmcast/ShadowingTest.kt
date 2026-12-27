package app.calmcast

import app.calmcast.audio.*
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class ShadowingTest {
 private val rows=decodeWords(File("src/main/assets/collocation/v1.json").readText())
 private val state=MutableStateFlow(Narration())
 private val voice=TestVoice()
 private val saved=mutableListOf<WordResume>()
 private var now=10000L
 private val reader=CollocationReader(state,voice,CoroutineScope(Dispatchers.Unconfined+SupervisorJob()),{now},{},{saved.add(it)},{})
 private fun choose(coach:Coaching){
 reader.configure(SpeechOptions(mode="Both",coach=coach,phraseGap=0,sentenceGap=0))
 }
 private fun speak(text:String,duration:Long=4000){
 assertEquals(text,voice.spoken.last())
 voice.begin()
 now+=duration
 voice.finish(true)
 }
 @Test fun previousEntryAndGuidedSequence(){
 choose(Coaching(PracticeMode.Guided))
 reader.play(rows,2)
 val stale=voice.finish
 reader.previousPractice()
 stale(true)
 val word=rows[1]
 assertEquals(word,state.value.item)
 speak("Let’s try this phrase.")
 assertEquals(.75f,voice.rate,0f)
 speak(word.phrase)
 speak(word.example)
 speak("Your turn.")
 assertEquals(Phase.Responding,state.value.phase)
 assertEquals(word.example,state.value.text)
 assertEquals(6200L,saved.last().remaining)
 now+=1300
 reader.pause()
 assertEquals(4900L,saved.last().remaining)
 val resume=saved.last()
 reader.restore(resume.resolve(rows),resume)
 assertEquals(Phase.Responding,state.value.phase)
 reader.proceed()
 speak("Once again, naturally.")
 assertEquals(1f,voice.rate,0f)
 speak(word.example)
 speak("Your turn.")
 reader.proceed()
 speak("One more time, with confidence.")
 assertEquals(1.1f,voice.rate,0f)
 speak(word.example)
 speak("Your turn.")
 reader.proceed()
 assertEquals(rows[2],state.value.item)
 assertEquals(0,state.value.round)
 reader.close()
 }
 @Test fun allSoloModesAndManualContinue(){
 val word=rows[0]
 for(mode in listOf(PracticeMode.Echo,PracticeMode.Slow,PracticeMode.Natural,PracticeMode.Fluent,PracticeMode.Phrase,PracticeMode.Sentence,PracticeMode.Together)){
 choose(Coaching(mode,cues=false,response="Manual continue"))
 reader.play(rows)
 if(mode!=PracticeMode.Sentence)speak(word.phrase)
 if(mode==PracticeMode.Echo){
 assertEquals(Phase.Waiting,state.value.phase)
 reader.toggle()
 }
 if(mode!=PracticeMode.Phrase)speak(word.example)
 if(mode!=PracticeMode.Together){
 assertEquals(Phase.Waiting,state.value.phase)
 assertFalse(state.value.active)
 reader.proceed()
 }
 assertEquals(rows[1],state.value.item)
 reader.pause()
 }
 reader.close()
 }
 @Test fun roundSelectionAndReplay(){
 choose(Coaching(PracticeMode.Continuous,listOf(0,2),false))
 reader.play(rows,rows.lastIndex)
 reader.skipRound()
 assertEquals(2,state.value.round)
 reader.repeatLine(false)
 assertEquals(rows.last().phrase,voice.spoken.last())
 reader.repeatLine(true)
 assertEquals(rows.last().example,voice.spoken.last())
 reader.repeatRound()
 assertEquals(2,state.value.round)
 speak(rows.last().example,9000)
 assertEquals(12450L,saved.last().remaining)
 reader.proceed()
 assertEquals(0,state.value.index)
 assertEquals(0,state.value.round)
 reader.close()
 }
 @Test fun automaticHandsFreeResponse()=runBlocking{
 choose(Coaching(PracticeMode.Sentence,cues=false,response="Custom",custom=1))
 reader.play(rows)
 speak(rows[0].example)
 assertEquals(Phase.Responding,state.value.phase)
 // The reader advances the index before dispatching the next speech request.
 withTimeout(5000){while(voice.spoken.size < 2)delay(25)}
 assertEquals(1,state.value.index)
 assertEquals(listOf(rows[0].example,rows[1].example),voice.spoken)
 reader.close()
 }
 @Test fun responseChoicesAndCacheLimits(){
 listOf(3,5,8,10,15).forEach{assertEquals(it*1000L,Coaching(response=it.toString()).interval(2000))}
 val cache=ClipCache(16)
 val keys=rows.take(4).map{AudioKey(it.phrase,"English",1f,1f)}
 val small=Clip(16000,ByteArray(8),emptyList())
 cache.put(keys[0],small);cache.put(keys[1],small)
 assertSame(small,cache[keys[0]])
 cache.put(keys[2],small)
 cache.put(keys[3],Clip(16000,ByteArray(18),emptyList()))
 assertNull(cache[keys[1]])
 assertNull(cache[keys[3]])
 assertEquals(16,cache.size)
 cache.clear()
 assertEquals(0,cache.size)
 }
}

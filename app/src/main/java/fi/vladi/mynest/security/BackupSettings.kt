package fi.vladi.mynest.security
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.Settings
import java.io.*
import java.util.Currency

internal data class BackupSettings(val settings:Settings,val language:String)
internal fun encodeSettings(value:BackupSettings):ByteArray{
 val b=ByteArrayOutputStream();DataOutputStream(b).use{out->
  val s=value.settings
  out.writeUTF(s.theme);out.writeBoolean(s.onboarded);out.writeUTF(s.country);out.writeUTF(s.currency);out.writeUTF(s.units)
  out.writeUTF(s.dashboard.order.joinToString(","));out.writeUTF(s.dashboard.hidden.sorted().joinToString(","));out.writeUTF(value.language)
 }
 return b.toByteArray()
}
internal fun decodeSettings(bytes:ByteArray):BackupSettings{
 require(bytes.size<=8192)
 return DataInputStream(ByteArrayInputStream(bytes)).use{input->
  val theme=input.readUTF();val onboarded=input.readBoolean();val country=input.readUTF();val currency=input.readUTF();val units=input.readUTF()
  val order=input.readUTF().split(",").filter{it.isNotBlank()};val hidden=input.readUTF().split(",").filter{it.isNotBlank()}.toSet()
  val language=input.readUTF()
  require(input.read()==-1&&theme in (setOf("system","light","dark")+premiumThemes)&&units in setOf("metric","imperial"))
  require(country.isBlank()||country.matches(Regex("[A-Z]{2}")))
  require(currency.isBlank()||Currency.getInstance(currency).defaultFractionDigits in 0..4)
  require(language.isBlank()||languages.any{it.tag==language})
  BackupSettings(Settings(theme,onboarded,country,currency,units,DashboardLayout(order,hidden).normalized()),language)
 }
}

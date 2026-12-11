package fi.vladi.mynest.monetization
import androidx.compose.runtime.staticCompositionLocalOf
internal data class PremiumUi(val allowed:Boolean,val open:()->Unit){
 val suffix get()=if(allowed)"" else " · Premium"
 fun run(action:()->Unit){if(allowed)action()else open()}
}
internal val LocalPremiumUi=staticCompositionLocalOf{PremiumUi(false,{})}

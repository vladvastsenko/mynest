package fi.vladi.mynest.feature.branding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*

private val Cream=Color(0xFFFFF3E2)
private val Forest=Color(0xFF30493C)

@Composable private fun BrandArtwork(modifier:Modifier=Modifier){
    Box(modifier.background(Cream),contentAlignment=Alignment.Center){
        Image(painterResource(R.drawable.mynest_welcome),contentDescription=null,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
    }
}

@Composable internal fun WelcomeArtwork(greetingText:String=""){
    Column(Modifier.fillMaxSize().background(Cream).safeDrawingPadding()){
        if(greetingText.isNotBlank()){
            Text(greetingText,modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),
                color=Forest,style=MaterialTheme.typography.headlineMedium,textAlign=TextAlign.Center,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        BrandArtwork(Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable internal fun LanguagePicker(initial:String,firstRun:Boolean=false,busy:Boolean=false,onChoose:(String)->Unit){
    var selected by rememberSaveable{mutableStateOf(suggestedLanguage(initial))}
    var expanded by remember{mutableStateOf(false)}
    val current=languages.first{it.tag==selected}
    val colors=lightColorScheme(primary=Color(0xFF466F59),surface=Cream,background=Cream,onSurface=Forest,onBackground=Forest)
    if(firstRun){
        MaterialTheme(colorScheme=colors){
            BoxWithConstraints(Modifier.fillMaxSize().background(Cream).safeDrawingPadding()){
                if(maxWidth>maxHeight){
                    Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically){
                        BrandArtwork(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.weight(1f).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            LanguageControls(current,expanded,{expanded=it},{selected=it},busy,onChoose)
                        }
                    }
                }else{
                    Column(Modifier.fillMaxSize()){
                        BrandArtwork(Modifier.weight(1f).fillMaxWidth())
                        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            LanguageControls(current,expanded,{expanded=it},{selected=it},busy,onChoose)
                        }
                    }
                }
            }
        }
    }else{
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),contentAlignment=Alignment.TopCenter){
            Column(Modifier.widthIn(max=480.dp).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                LanguageControls(current,expanded,{expanded=it},{selected=it},busy,onChoose)
            }
        }
    }
}

@Composable private fun LanguageControls(current:Language,expanded:Boolean,setExpanded:(Boolean)->Unit,select:(String)->Unit,busy:Boolean,onChoose:(String)->Unit){
    Text(stringResource(R.string.choose_language),style=MaterialTheme.typography.titleLarge)
    Box(Modifier.fillMaxWidth()){
        OutlinedButton(onClick={setExpanded(true)},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("mynest-language-selector")){
            Text(languageFlag(current.tag)+"  "+current.label,modifier=Modifier.weight(1f))
            Icon(Icons.Outlined.ArrowDropDown,contentDescription=null)
        }
        DropdownMenu(expanded=expanded,onDismissRequest={setExpanded(false)},modifier=Modifier.heightIn(max=380.dp)){
            languages.forEach{language->
                DropdownMenuItem(modifier=Modifier.testTag("mynest-language-${language.tag}"),text={Text(languageFlag(language.tag)+"  "+language.label)},onClick={select(language.tag);setExpanded(false)})
            }
        }
    }
    Button(onClick={onChoose(current.tag)},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("mynest-language-continue")){
        Text(stringResource(R.string.continue_action))
    }
}

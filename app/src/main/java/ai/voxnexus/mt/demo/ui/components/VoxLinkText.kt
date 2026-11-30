package ai.voxnexus.mt.demo.ui.components

import ai.voxnexus.mt.demo.ui.theme.LocalVox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration

/**
 * [text] with its first occurrence of [link] underlined; tapping it opens [url] in the browser. By default [link] is an
 * address without the scheme (see Links) and [url] that address over https.
 */
@Composable
fun VoxLinkText(
    text: String,
    link: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    url: String = "https://$link",
) {
    val linkStyle = TextLinkStyles(SpanStyle(color = LocalVox.current.primaryText, textDecoration = TextDecoration.Underline))
    val annotated = buildAnnotatedString {
        append(text)
        val start = text.indexOf(link)
        if (start >= 0) addLink(LinkAnnotation.Url(url, linkStyle), start, start + link.length)
    }
    Text(annotated, modifier, style = style, color = color, textAlign = textAlign)
}

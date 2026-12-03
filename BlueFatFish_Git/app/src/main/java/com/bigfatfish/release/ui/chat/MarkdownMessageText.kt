package com.bigfatfish.release.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bigfatfish.release.markdown.InlineKind
import com.bigfatfish.release.markdown.MarkdownBlock
import com.bigfatfish.release.markdown.parseMarkdownBlocks
import com.bigfatfish.release.markdown.tokenizeInline

/**
 * 轻量 Markdown 渲染（不引入三方库）。
 *
 * 背景：模型经常输出 `**加粗**`、`### 标题`、`- 列表`、反引号代码与 `$LaTeX$`，
 * 原先整段当纯文本渲染，星号和井号会原样显示。
 *
 * 支持：
 * - 块级：`#`~`######` 标题、`-`/`*`/`+` 与 `1.` 列表、`>` 引用、``` 代码块、`---` 分隔线
 * - 行内：`**粗体**`、`*斜体*`、`` `代码` ``、`[文字](链接)`、`$行内公式$`、`$$块级公式$$`
 *
 * 公式不做排版（客户端没有 TeX 引擎），按官方 App 的做法用灰底 + 等宽字体显示原文。
 * 解析逻辑在 `com.bigfatfish.release.markdown` 包里，导出 .docx 时复用同一套块/行内模型。
 */
@Composable
fun MarkdownMessageText(
    markdown: String,
    textColor: Color,
    linkColor: Color,
    codeBackground: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val lineHeight = (fontSize.value * 1.5f).sp

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> Text(
                    text = annotate(block.text, linkColor, codeBackground, bold = true, fontSize = fontSize),
                    style = TextStyle(
                        color = textColor,
                        fontSize = when (block.level) {
                            1 -> fontSize * 1.3f
                            2 -> fontSize * 1.18f
                            else -> fontSize * 1.08f
                        },
                        fontWeight = FontWeight.Bold,
                        lineHeight = lineHeight
                    )
                )

                is MarkdownBlock.Paragraph -> Text(
                    text = annotate(block.text, linkColor, codeBackground, fontSize = fontSize),
                    style = TextStyle(color = textColor, fontSize = fontSize, lineHeight = lineHeight)
                )

                is MarkdownBlock.ListItem -> Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = block.marker,
                        style = TextStyle(color = textColor, fontSize = fontSize, lineHeight = lineHeight)
                    )
                    Box(Modifier.width(6.dp))
                    Text(
                        text = annotate(block.text, linkColor, codeBackground, fontSize = fontSize),
                        style = TextStyle(color = textColor, fontSize = fontSize, lineHeight = lineHeight),
                        modifier = Modifier.weight(1f)
                    )
                }

                is MarkdownBlock.Quote -> Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height((fontSize.value * 1.4f).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(codeBackground)
                    )
                    Box(Modifier.width(8.dp))
                    Text(
                        text = annotate(block.text, linkColor, codeBackground, fontSize = fontSize),
                        style = TextStyle(
                            color = textColor.copy(alpha = 0.85f),
                            fontSize = fontSize,
                            lineHeight = lineHeight
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                is MarkdownBlock.Code -> {
                    val context = LocalContext.current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(codeBackground)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (block.language.isEmpty()) "代码" else block.language,
                                fontSize = 10.sp,
                                color = textColor.copy(alpha = 0.6f),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "复制",
                                fontSize = 11.sp,
                                color = linkColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { copyCode(context, block.code) }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = block.code,
                            style = TextStyle(
                                color = textColor,
                                fontSize = (fontSize.value - 1f).sp,
                                lineHeight = (fontSize.value * 1.4f).sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }

                MarkdownBlock.Divider -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(codeBackground)
                )
            }
        }
    }
}

private fun annotate(
    markdown: String,
    linkColor: Color,
    codeBackground: Color,
    bold: Boolean = false,
    fontSize: TextUnit = 14.sp
): AnnotatedString = buildAnnotatedString {    val baseWeight = if (bold) FontWeight.Bold else FontWeight.Normal
    tokenizeInline(markdown).forEach { token ->
        when (token.kind) {
            InlineKind.TEXT -> withStyle(SpanStyle(fontWeight = baseWeight)) { append(token.text) }
            InlineKind.BOLD -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.text) }
            InlineKind.ITALIC -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(token.text) }
            InlineKind.CODE -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)
            ) { append(token.text) }
            InlineKind.MATH -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = codeBackground,
                    fontSize = (fontSize.value - 1f).sp
                )
            ) {
                append(' ')
                append(token.text)
                append(' ')
            }
            InlineKind.LINK -> withStyle(SpanStyle(color = linkColor)) { append(token.text) }
        }
    }
}
/** 代码块一键复制 */
private fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
    Toast.makeText(context, "代码已复制", Toast.LENGTH_SHORT).show()
}
package com.fongmi.android.tv.utils;

/**
* 显示层名称清洗：剥掉站名 / 分类名首尾独立成段的类型标记（如 [py]、［JS］、）。
*
* 规则（只改显示，数据与存储原样不动）：
* 1. 只处理字符串开头或结尾的括号段，名称中部的括号内容一律保留。
* 2. 括号含半角 []、全角 ［］ 与 三种。
* 3. 括号内文本须为「类型标记」才剥：长度 1–8、只含 ASCII 字母 / 数字与 +. _ -、
* 且至少含一个字母。因此 [高清]、[2024]、（国语）等描述性或纯数字标注不会被误伤。
* 4. 首尾可叠加多段（如 [py][js]名称[4K]），循环剥净；剥后顺带去掉紧邻的分隔符
* （空格、|、·、┆、┃、｜、•）。
* 5. 若剥完为空，回退返回原名（清洗后名称绝不能为空）。
*
* cleanGroup 专供「分类（分组）」字符串：分组本身就是 Site.getGroups() 从站名里
* 摘出的括号段、生成时被统一包成 "[xxx]"，那对括号是结构而非名称内容，显示时
* 整对去掉、只留段内文字（[py] → py、[电影] → 电影）；筛选 / 匹配仍走原始字符串。
*/
public final class NameCleaner {

private NameCleaner() {
}

public static String clean(String name) {
if (name == null) return "";
String result = name.trim();
if (result.isEmpty()) return result;
boolean changed = true;
while (changed) {
changed = false;
String head = stripHead(result);
if (head!= null) {
result = head;
changed = true;
}
String tail = stripTail(result);
if (tail!= null) {
result = tail;
changed = true;
}
}
return result.isEmpty()? name.trim(): result;
}

/** 分类（分组）显示：整串就是一个括号段时去掉外层结构括号，只留段内文字。 */
public static String cleanGroup(String group) {
if (group == null) return "";
String text = group.trim();
if (text.length() >= 3 && isPair(text.charAt(0), text.charAt(text.length() - 1))) {
String inner = text.substring(1, text.length() - 1).trim();
if (!inner.isEmpty()) return clean(inner);
}
return clean(text);
}

private static boolean isPair(char open, char close) {
return (open == '[' && close == ']') || (open == '［' && close == '］') || (open == '【' && close == '】');
}

private static String stripHead(String text) {
if (text.isEmpty()) return null;
int close = matchingClose(text, 0);
if (close < 0) return null;
if (!isMarker(text.substring(1, close))) return null;
return stripLeadingSeparators(text.substring(close + 1));
}

private static String stripTail(String text) {
if (text.isEmpty()) return null;
int open = matchingOpen(text, text.length() - 1);
if (open < 0) return null;
if (!isMarker(text.substring(open + 1, text.length() - 1))) return null;
return stripTrailingSeparators(text.substring(0, open));
}

/** text[start] 为开括号时，返回配对闭括号下标；标记段最长 10 字，过长不算独立标记。 */
private static int matchingClose(String text, int start) {
char open = text.charAt(start);
char close;
if (open == '[') close = ']';
else if (open == '［') close = '］';
        else if (open == '\u3010') close = '\u3011';
else return -1;
int limit = Math.min(text.length(), start + 11);
for (int i = start + 1; i < limit; i++) if (text.charAt(i) == close) return i;
return -1;
}

/** text[end] 为闭括号时，返回配对开括号下标。 */
private static int matchingOpen(String text, int end) {
char close = text.charAt(end);
char open;
if (close == ']') open = '[';
else if (close == '］') open = '［';
else if (close == '】') open = '【';
else return -1;
int limit = Math.max(0, end - 11);
for (int i = end - 1; i >= limit; i--) if (text.charAt(i) == open) return i;
return -1;
}

static boolean isMarker(String inner) {
String token = inner == null? "": inner.trim();
if (token.isEmpty() || token.length() > 8) return false;
boolean hasLetter = false;
for (int i = 0; i < token.length(); i++) {
char c = token.charAt(i);
if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) hasLetter = true;
else if ((c >= '0' && c <= '9') || c == '+' || c == '.' || c == '_' || c == '-') continue;
else return false;
}
return hasLetter;
}

private static String stripLeadingSeparators(String text) {
int i = 0;
while (i < text.length() && isSeparator(text.charAt(i))) i++;
return text.substring(i);
}

private static String stripTrailingSeparators(String text) {
int i = text.length();
while (i > 0 && isSeparator(text.charAt(i - 1))) i--;
return text.substring(0, i);
}

private static boolean isSeparator(char c) {
return c == ' ' || c == '|' || c == '·' || c == '　' || c == '┆' || c == '┃' || c == '｜' || c == '•';
}
}

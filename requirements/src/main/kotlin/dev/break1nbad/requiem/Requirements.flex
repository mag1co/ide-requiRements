package dev.break1nbad.requiem.lexer;

import com.intellij.lexer.FlexLexer;
import com.intellij.psi.tree.IElementType;
import java.util.ArrayDeque;
import java.util.Deque;

import static com.intellij.psi.TokenType.BAD_CHARACTER;
import static com.intellij.psi.TokenType.WHITE_SPACE;
import static dev.break1nbad.requiem.psi.Types.*;

%%

%{
  public RequirementsLexer() {
      this((java.io.Reader)null);
  }

  Deque<Integer> stack = new ArrayDeque<>();

  public final void yypush(int newState) {
      yybegin(newState);
      stack.push(newState);
  }

  public final int yypop() {
      if (stack.size() == 0) {
          yyinitial();
          return YYINITIAL;
      }

      int state = stack.pop();

      if (stack.peek() == null) {
          yyinitial();
      } else {
          yybegin(stack.peek());
      }

      return state;
  }

  public final void yyinitial() {
      stack.clear();
      yypush(YYINITIAL);
  }
%}

%public
%class RequirementsLexer
%implements FlexLexer
%function advance
%type IElementType
%unicode

CRLF=\R
WHITE_SPACE=[\ \t\f]
SPACE=[\ ]
END_OF_LINE_COMMENT=("#")[^\r\n]*
SEMICOLON=";"
COMMA=","
SINGLE_QUOTE="'"
DOUBLE_QUOTE="\""
DOT="."
LBRACE="{"
RBRACE="}"
LBRACKET="["
RBRACKET="]"
LPARENTHESIS="("
RPARENTHESIS=")"
COLON=":"
AT="@"
SLASH="/"
BACKSLASH="\\"
PLUS="+"
MINUS="-"
EQUAL="="
EXCLAMATION="!"
TILDA="~"
CARET="^"
ASTERISK="*"
PERCENT="%"
AMPERSAND="&"
DOLLAR="$"
HASH="#"
OR="|"
AND="&&"
OR_OR="||"

ALPHA=[A-Za-z]
DIGIT=[0-9]
HEXDIG=[0-9A-Fa-f]
ALNUM={ALPHA}|{DIGIT}
XALPHA={ALNUM}|[a-zA-Z0-9\-_.!~*'()]
ALPHA_NUM={ALPHA}|{DIGIT}|[_\-]
OTHER_LETTER=[_\.]
UNRESERVED={ALPHA}|{DIGIT}|{OTHER_LETTER}|[\-~]
SUB_DELIMS=[!$&'()*+,;=]
PCT_ENCODED="%"{HEXDIG}{HEXDIG}
EOL=\n|\r|\r\n
REF_FILE_PATH=(\.)?([^;]|"\\;")*
FILE_PATH=([^;]|"\\;")*
OPTION_NAME=[\--A-Za-z][\-A-Za-z0-9_]*
REQ_NAME=[^[\]\r\n;#]+
EDITABLE="--editable"
NAME=[A-Za-z0-9]([A-Za-z0-9._-])*
NAME_EXT={NAME}("."{NAME})?
VERSION=[vV]?{DIGIT}+(\.{DIGIT}+)*
URL_SCHEME=("http"|"https"|"file")
VERSION_ID="v"{HEXDIG}+
PATH_URL="file:"((\/\/[^/\n ]*)|\/)
DEC_OCTET=({DIGIT})|([1-9]{DIGIT})|("1"{DIGIT}{DIGIT})|("2"[0-4]{DIGIT})|("25"[0-5])

ENV_VAR=[a-zA-Z]([a-zA-Z0-9_])*
ENV_VAR_VALUE=[^ \r\n()&\|;]+
ENV_MARKER=(" in | not in | == | != | =~ | !~ | ~= | <> | < | <= | > | >= | === ")
VERSION_CMP=("=="|">="|"<="|"<"|">"|"~="|"!="|"===")

%state LONG_OPTION_STATE
%state OPTION_STATE
%state WAITING_VALUE
%state EDITABLE_STATE
%state ENV_VAR_STATE
%state ENV_MARKER_STATE
%state ENV_VAR_VALUE_STATE
%state URI
%state PATH
%state REF_PATH
%state SHORT_OPTION_STATE
%state NAME_STATE
%state VERSION_CMP_STATE
%state VERSION_STATE

%%
<YYINITIAL> {
    {WHITE_SPACE}+          { return WHITE_SPACE; }

    {EDITABLE}              { yypush(EDITABLE_STATE); return EDITABLE; }

    {END_OF_LINE_COMMENT}   { return COMMENT; }

    {URL_SCHEME}            { yypush(URI); return URL_SCHEME; }

    "-"                     { yypush(SHORT_OPTION_STATE); return BAD_CHARACTER; }
    "--"                    { yypush(LONG_OPTION_STATE); return BAD_CHARACTER; }

    {NAME_EXT}              { yypush(NAME_STATE); return NAME; }

    {LPARENTHESIS}          { yypush(VERSION_CMP_STATE); return LPARENTHESIS; }

    "/"                     { yypush(PATH); return BAD_CHARACTER; }
    {REF_FILE_PATH}         { yypush(REF_PATH); return REF_FILE_PATH; }
}

<LONG_OPTION_STATE> {
    "index-url"              { yypush(URI); return INDEX_URL; }
    "extra-index-url"        { yypush(URI); return EXTRA_INDEX_URL; }
    "no-index"               { return NO_INDEX; }
    "constraint"             { yypush(URI); return CONSTRAINT; }
    "no-binary"              { yypush(NAME_STATE); return NO_BINARY; }
    "only-binary"            { yypush(NAME_STATE); return ONLY_BINARY; }
    "prefer-binary"          { yypush(NAME_STATE); return PREFER_BINARY; }
    "require-hashes"         { return REQUIRE_HASHES; }
    "pre"                    { return PRE; }
    "trusted-host"           { yypush(URI); return TRUSTED_HOST; }
    "use-feature"            { yypush(URI); return USE_FEATURE; }
    "find-links"             { yypush(URI); return FIND_LINKS; }
    "extra-index"            { yypush(URI); return EXTRA_INDEX_URL; }
    "f"                      { yypush(URI); return FIND_LINKS; }
    "i"                      { yypush(URI); return INDEX_URL; }
    {OPTION_NAME}            { return OPTION_NAME; }
}

<SHORT_OPTION_STATE> {
    "f"                     { yypush(URI); return FIND_LINKS; }
    "i"                     { yypush(URI); return INDEX_URL; }
    {OPTION_NAME}           { return OPTION_NAME; }
}

<OPTION_STATE> {
    {EQUAL}                 { yypush(WAITING_VALUE); return EQUAL; }
}

<WAITING_VALUE> {
    {NAME}                  { yypush(NAME_STATE); return NAME; }
}

<PATH> {
    {FILE_PATH}             { return FILE_PATH; }
}

<REF_PATH> {
    {LBRACKET}              { yypush(NAME_STATE); return LBRACKET; }
}

<NAME_STATE> {
    {LBRACKET}              { yypush(YYINITIAL); return LBRACKET; }
    {RBRACKET}              { return RBRACKET; }
    {SEMICOLON}             { yypush(ENV_VAR_STATE); return SEMICOLON; }
    {VERSION_CMP}           { yypush(VERSION_STATE); return VERSION_CMP; }
    {LPARENTHESIS}          { yypush(VERSION_CMP_STATE); return LPARENTHESIS; }
}

<EDITABLE_STATE> {
    {SPACE}                 { return WHITE_SPACE; }
    {FILE_PATH}             { return FILE_PATH; }
}

<VERSION_CMP_STATE> {
    {VERSION_CMP}           { yypush(VERSION_STATE); return VERSION_CMP; }
    {VERSION}               { return VERSION; }
    {COMMA}                 { return COMMA; }
    {RPARENTHESIS}          { yypop(); return RPARENTHESIS; }
}

<VERSION_STATE> {
    {VERSION}               { yypop(); return VERSION; }
}

<URI> {
    {AT}                    { return AT; }
    {HASH}                  { yypush(NAME_STATE); return HASH; }
    {COLON}                 { return COLON; }
    {SLASH}                 { return SLASH; }
    {LBRACKET}              { return LBRACKET; }
    {RBRACKET}              { return RBRACKET; }
    {DOT}                   { return DOT; }
    {UNRESERVED}            { return UNRESERVED; }
    {SUB_DELIMS}            { return SUB_DELIMS; }
    {PCT_ENCODED}           { return PCT_ENCODED; }
    {DEC_OCTET}             { return DEC_OCTET; }
    {VERSION_ID}            { return VERSION_ID; }
    {HEXDIG}                { return HEXDIG; }
}

<ENV_VAR_STATE> {
    {ENV_VAR}               { yypush(ENV_MARKER_STATE); return ENV_VAR; }
}

<ENV_MARKER_STATE> {
    {ENV_MARKER}            { yypush(ENV_VAR_VALUE_STATE); return ENV_MARKER; }
}

<ENV_VAR_VALUE_STATE> {
    {SEMICOLON}             { yypush(ENV_VAR_STATE); return SEMICOLON; }
    {AND}                   { return AND; }
    {OR_OR}                 { return OR; }
    {LPARENTHESIS}          { return LPARENTHESIS; }
    {RPARENTHESIS}          { return RPARENTHESIS; }
    {ENV_VAR_VALUE}         { return ENV_VAR_VALUE; }
}

{EOL}                        { yyinitial(); return EOL; }

[^]                          { yyinitial(); return BAD_CHARACTER; }

/**
 * 이름의 마지막 글자에 맞춰 주격 조사를 고른다("지아" → "가", "민수" → "이").
 * 한글 음절이 아니면(영문 등) "이(가)"를 돌려준다. 호출부가 `${name}${subjectJosa(name)}` 로 붙여 쓴다.
 */
export function subjectJosa(name: string): string {
  const last = name.trim().slice(-1);
  const code = last.codePointAt(0);
  if (code == null || code < 0xac00 || code > 0xd7a3) {
    return '이(가)';
  }
  const hasFinalConsonant = (code - 0xac00) % 28 !== 0;
  return hasFinalConsonant ? '이' : '가';
}

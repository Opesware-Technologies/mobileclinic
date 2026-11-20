/** Building blocks of the native sign-in screen: brand mark, identifier field (type chip + country code), password, OTP boxes, language toggle. */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useRef, useState, type ComponentRef } from 'react';
import { Image, Pressable, StyleSheet, TextInput, View, type TextInputProps } from 'react-native';
import { Sheet } from '../../ui/patterns';
import { T } from '../../ui/components';
import { colors, MAX_FONT_SCALE, MIN_TOUCH, radius, space, tabular } from '../../ui/theme';
import { COUNTRIES, detectIdentifier, hasExplicitCountry, type Country, type IdentifierKind } from './identifier';
import { OTP_LENGTH, sanitizeOtp } from './loginMachine';
import { useLT } from './strings';

/** Transparent "m + cross" mark (no tile, no background, no border, no shadow), rendered from the brand SVG at 3x. */
export function BrandMark({ width = 88 }: { width?: number }) {
  return (
    <Image source={require('../../../assets/brand-mark.png')} resizeMode="contain" accessibilityIgnoresInvertColors
      style={{ width, height: Math.round(width * 481 / 624) }} accessibilityElementsHidden importantForAccessibility="no" />
  );
}

const KIND_ICON: Record<Exclude<IdentifierKind, 'empty'>, keyof typeof Ionicons.glyphMap> = { phone: 'call-outline', email: 'mail-outline', staffId: 'id-card-outline' };

export function KindChip({ kind }: { kind: IdentifierKind }) {
  const { t } = useLT();
  if (kind === 'empty') return null;
  const label = kind === 'phone' ? t('kindPhone') : kind === 'email' ? t('kindEmail') : t('kindStaff');
  return (
    <View style={s.chip} accessibilityLiveRegion="polite" accessibilityLabel={label} testID="identifier-kind">
      <Ionicons name={KIND_ICON[kind]} size={14} color={colors.tealText} />
      <T variant="small" style={{ color: colors.tealText, fontWeight: '600' }}>{label}</T>
    </View>
  );
}

export function IdentifierField({ value, onChange, country, onCountry, onSubmit, editable = true }: {
  value: string; onChange: (v: string) => void; country: Country; onCountry: (c: Country) => void; onSubmit: () => void; editable?: boolean;
}) {
  const { t, lang } = useLT();
  const [focused, setFocused] = useState(false);
  const [picker, setPicker] = useState(false);
  const kind = detectIdentifier(value);
  const showCountry = kind === 'phone' && !hasExplicitCountry(value, country);
  return (
    <View style={{ marginBottom: space.l }}>
      <View style={s.labelRow}>
        <T variant="label" nativeID="identifier-label" style={{ flexShrink: 1 }}>{t('identifier')}</T>
        <KindChip kind={kind} />
      </View>
      <View style={[s.inputWrap, focused && s.focused]}>
        {showCountry ? (
          <Pressable onPress={() => setPicker(true)} accessibilityRole="button" accessibilityLabel={`${t('country')}: ${t('countrySelected', { name: country.name[lang], dial: country.dial })}`}
            accessibilityHint={t('countryPick')} style={s.prefix} hitSlop={4}>
            <T num style={{ color: colors.navy, fontWeight: '600' }}>{`${country.iso} +${country.dial}`}</T>
            <Ionicons name="chevron-down" size={16} color={colors.textMuted} />
          </Pressable>
        ) : null}
        <TextInput
          value={value} onChangeText={onChange} editable={editable}
          allowFontScaling maxFontSizeMultiplier={MAX_FONT_SCALE} placeholderTextColor={colors.textMuted}
          accessibilityLabel={t('identifier')} aria-labelledby="identifier-label"
          autoCapitalize="none" autoCorrect={false} spellCheck={false}
          autoComplete="username" textContentType="username" importantForAutofill="yes"
          keyboardType="default" returnKeyType="next" onSubmitEditing={onSubmit} submitBehavior="submit"
          onFocus={() => setFocused(true)} onBlur={() => setFocused(false)}
          style={[s.input, kind === 'phone' && tabular]} testID="identifier"
        />
      </View>
      <Sheet visible={picker} onClose={() => setPicker(false)} title={t('countryPick')}>
        {COUNTRIES.map((c) => (
          <Pressable key={c.iso} onPress={() => { onCountry(c); setPicker(false); }} accessibilityRole="button" accessibilityState={{ selected: c.iso === country.iso }}
            style={s.countryRow}>
            <T style={{ flex: 1 }}>{c.name[lang]}</T>
            <T num muted>{`+${c.dial}`}</T>
            {c.iso === country.iso ? <Ionicons name="checkmark" size={20} color={colors.teal} /> : <View style={{ width: 20 }} />}
          </Pressable>
        ))}
      </Sheet>
    </View>
  );
}

/** Optional clinic (tenant) code, shown under the identifier when it looks like a staff ID (staff IDs are unique per clinic). */
export function ClinicCodeField({ value, onChange, onSubmit, editable = true }: { value: string; onChange: (v: string) => void; onSubmit: () => void; editable?: boolean }) {
  const { t } = useLT();
  const [focused, setFocused] = useState(false);
  return (
    <View style={{ marginBottom: space.l }}>
      <View style={s.labelRow}><T variant="label" nativeID="clinic-label">{t('clinicCode')}</T></View>
      <View style={[s.inputWrap, focused && s.focused]}>
        <TextInput value={value} onChangeText={onChange} editable={editable} allowFontScaling maxFontSizeMultiplier={MAX_FONT_SCALE}
          placeholder={t('clinicCodePlaceholder')} placeholderTextColor={colors.textMuted}
          accessibilityLabel={t('clinicCode')} accessibilityHint={t('clinicCodeHint')} aria-labelledby="clinic-label"
          autoCapitalize="characters" autoCorrect={false} spellCheck={false} autoComplete="off" returnKeyType="next" onSubmitEditing={onSubmit} submitBehavior="submit"
          onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} style={s.input} testID="clinic-code" />
      </View>
      <T variant="small" muted style={{ marginTop: space.xs }}>{t('clinicCodeHint')}</T>
    </View>
  );
}

/** Accessible single-choice select: a 44pt+ field that opens a sheet of radio rows (same pattern as the country picker). */
export function SelectField<V extends string>({ label, pickTitle, value, options, onChange, testID }: {
  label: string; pickTitle: string; value: V; options: { value: V; label: string }[]; onChange: (v: V) => void; testID?: string;
}) {
  const [open, setOpen] = useState(false);
  const current = options.find((o) => o.value === value);
  return (
    <View style={{ marginBottom: space.m }}>
      <View style={s.labelRow}><T variant="label">{label}</T></View>
      <Pressable onPress={() => setOpen(true)} accessibilityRole="button" accessibilityLabel={`${label}: ${current?.label ?? ''}`} accessibilityHint={pickTitle}
        style={[s.inputWrap, { paddingHorizontal: space.m, minHeight: Math.max(52, MIN_TOUCH) }]} testID={testID}>
        <T style={{ flex: 1, color: colors.text }}>{current?.label ?? ''}</T>
        <Ionicons name="chevron-down" size={18} color={colors.textMuted} />
      </Pressable>
      <Sheet visible={open} onClose={() => setOpen(false)} title={pickTitle}>
        <View accessibilityRole="radiogroup" accessibilityLabel={label}>
          {options.map((o) => (
            <Pressable key={o.value} onPress={() => { onChange(o.value); setOpen(false); }} accessibilityRole="radio" accessibilityState={{ checked: o.value === value, selected: o.value === value }}
              accessibilityLabel={o.label} style={s.countryRow} testID={testID ? `${testID}-${o.value}` : undefined}>
              <T style={{ flex: 1 }}>{o.label}</T>
              {o.value === value ? <Ionicons name="checkmark" size={20} color={colors.teal} /> : <View style={{ width: 20 }} />}
            </Pressable>
          ))}
        </View>
      </Sheet>
    </View>
  );
}

export function PasswordField({ value, onChange, onSubmit, inputRef, editable = true }: {
  value: string; onChange: (v: string) => void; onSubmit: () => void; inputRef?: React.RefObject<ComponentRef<typeof TextInput> | null>; editable?: boolean;
}) {
  const { t } = useLT();
  const [show, setShow] = useState(false);
  const [focused, setFocused] = useState(false);
  return (
    <View style={{ marginBottom: space.l }}>
      <T variant="label" style={{ marginBottom: space.s }} nativeID="password-label">{t('password')}</T>
      <View style={[s.inputWrap, focused && s.focused]}>
        <TextInput
          ref={inputRef} value={value} onChangeText={onChange} editable={editable} secureTextEntry={!show}
          allowFontScaling maxFontSizeMultiplier={MAX_FONT_SCALE}
          accessibilityLabel={t('password')} aria-labelledby="password-label"
          autoCapitalize="none" autoCorrect={false} spellCheck={false}
          autoComplete="current-password" textContentType="password" importantForAutofill="yes"
          returnKeyType="go" onSubmitEditing={onSubmit}
          onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} style={s.input} testID="password"
        />
        <Pressable onPress={() => setShow((v) => !v)} accessibilityRole="button" accessibilityLabel={show ? t('hidePassword') : t('showPassword')}
          accessibilityState={{ checked: show }} style={s.eye} testID="toggle-password">
          <Ionicons name={show ? 'eye-off-outline' : 'eye-outline'} size={22} color={colors.textMuted} />
        </Pressable>
      </View>
    </View>
  );
}

/**
 * Six boxes over ONE real input: typing, paste and the OS one-time-code autofill (iOS textContentType oneTimeCode, Android sms-otp) all
 * land in the same field; `onComplete` fires as soon as six digits are present (auto-advance).
 */
export function OtpBoxes({ value, onChange, onComplete, disabled, error }: {
  value: string; onChange: (v: string) => void; onComplete: (code: string) => void; disabled?: boolean; error?: boolean;
}) {
  const { t } = useLT();
  const ref = useRef<ComponentRef<typeof TextInput>>(null);
  const [focused, setFocused] = useState(true);
  const digits = value.split('');
  const set = (raw: string) => {
    const v = sanitizeOtp(raw);
    onChange(v);
    if (v.length === OTP_LENGTH) onComplete(v);
  };
  const inputProps: TextInputProps = {
    value, onChangeText: set, editable: !disabled, maxLength: OTP_LENGTH, autoFocus: true,
    keyboardType: 'number-pad', inputMode: 'numeric', textContentType: 'oneTimeCode', autoComplete: 'one-time-code',
    accessibilityLabel: t('otpField'), caretHidden: true, selectTextOnFocus: false,
  };
  return (
    <Pressable onPress={() => ref.current?.focus()} accessible={false} style={{ marginBottom: space.l }}>
      <View style={s.otpRow} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
        {Array.from({ length: OTP_LENGTH }, (_, i) => {
          const active = focused && !disabled && i === Math.min(digits.length, OTP_LENGTH - 1);
          return (
            <View key={i} style={[s.otpBox, active && s.focused, error && s.otpError]}>
              <T variant="title" num style={{ color: colors.navy }}>{digits[i] ?? ''}</T>
            </View>
          );
        })}
      </View>
      <TextInput ref={ref} {...inputProps} onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} style={s.otpHidden} testID="otp" />
    </Pressable>
  );
}

export function LangToggle({ lang, onChange }: { lang: 'en' | 'fr'; onChange: (l: 'en' | 'fr') => void }) {
  const { t } = useLT();
  return (
    <View style={s.lang} accessibilityRole="radiogroup" accessibilityLabel={t('language')}>
      {(['en', 'fr'] as const).map((l) => (
        <Pressable key={l} onPress={() => onChange(l)} accessibilityRole="radio" accessibilityState={{ checked: lang === l }}
          accessibilityLabel={l === 'en' ? t('langEn') : t('langFr')} style={[s.langItem, lang === l && s.langOn]} hitSlop={4}>
          <T variant="label" style={{ color: lang === l ? colors.navy : colors.textMuted }}>{l.toUpperCase()}</T>
        </Pressable>
      ))}
    </View>
  );
}

const s = StyleSheet.create({
  labelRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.s, marginBottom: space.s, minHeight: 24 },
  chip: { flexDirection: 'row', alignItems: 'center', gap: 4, borderRadius: radius.pill, borderWidth: 1, borderColor: colors.hairline, backgroundColor: colors.white, paddingHorizontal: space.s, paddingVertical: 2 },
  inputWrap: { minHeight: 52, flexDirection: 'row', alignItems: 'center', borderWidth: 1, borderColor: colors.border, borderRadius: radius.input, backgroundColor: colors.white },
  focused: { borderColor: colors.teal, borderWidth: 2 },
  input: { flex: 1, minWidth: 0, minHeight: 50, paddingHorizontal: space.m, color: colors.text, fontSize: 17, outlineWidth: 0 } as object,
  prefix: { flexDirection: 'row', alignItems: 'center', gap: 2, minHeight: MIN_TOUCH, paddingLeft: space.m, paddingRight: space.s, borderRightWidth: 1, borderRightColor: colors.hairline },
  eye: { width: MIN_TOUCH + 4, minHeight: MIN_TOUCH, alignItems: 'center', justifyContent: 'center' },
  countryRow: { flexDirection: 'row', alignItems: 'center', gap: space.m, minHeight: MIN_TOUCH + 4, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.hairline },
  otpRow: { flexDirection: 'row', justifyContent: 'space-between', gap: space.s },
  otpBox: { flex: 1, maxWidth: 56, aspectRatio: 0.86, minHeight: 52, borderRadius: radius.input, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.white, alignItems: 'center', justifyContent: 'center' },
  otpError: { borderColor: colors.danger, borderWidth: 2 },
  otpHidden: { position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, opacity: 0, color: 'transparent' },
  lang: { flexDirection: 'row', borderRadius: radius.pill, borderWidth: 1, borderColor: colors.hairline, backgroundColor: colors.white, padding: 2 },
  langItem: { minWidth: MIN_TOUCH, minHeight: 36, paddingHorizontal: space.m, alignItems: 'center', justifyContent: 'center', borderRadius: radius.pill },
  langOn: { backgroundColor: colors.navyTint },
});

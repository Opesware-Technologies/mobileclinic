/**
 * The achievement share card: ONE component holds the layout (story 1080×1920 or square 1080×1080 units, scaled to `width`); the pattern comes from
 * guilloche.ts + guilloche.config.ts. Shows only: photo, name, role/department, optional staff ID, period, 3–6 counts of the staff member's own
 * work, the thank-you message and a real QR to the public verification page. No patient data. Captured at 2160 px wide by react-native-view-shot.
 */
import { forwardRef, useMemo, type ComponentRef } from 'react';
import { Image, Text, View, type TextStyle } from 'react-native';
import Svg, { Path, Rect, Text as SvgText, TextPath, Defs } from 'react-native-svg';
import { toQR } from 'toqr';
import type { Lang } from '../i18n';
import { CARD_COLORS as C, CARD_FONTS, LAYERS, SQUARE, STORY } from './guilloche.config';
import { generatePattern } from './guilloche';
import { initials, type StaffProfileFields } from './profile';
import { achText, metricLabel } from './strings';

export type CardFormat = 'story' | 'square';
export type CardHandle = ComponentRef<typeof View>;
export interface CardCount { key: string; count: number }
export interface ShareCardProps {
  format: CardFormat; width: number; lang: Lang; profile: StaffProfileFields; periodLabel: string; heroLabel: string;
  /** The headline count (largest number); the rest go in the grid. */
  hero: CardCount | null; counts: CardCount[]; message: string; verificationUrl: string; seed: string; organisationName?: string | null;
}

const fmt = (n: number, lang: Lang) => new Intl.NumberFormat(lang === 'fr' ? 'fr-FR' : 'en-GB').format(n).replace(/ | /g, ' ');

/** QR modules of `value` as one SVG path (n×n viewBox). */
export function qrPath(value: string): { n: number; d: string } {
  const bits = toQR(value);
  const n = Math.round(Math.sqrt(bits.length));
  let d = '';
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (bits[y * n + x] === 1) d += `M${x} ${y}h1v1h-1z`;
  return { n, d };
}

export function QrSvg({ value, size }: { value: string; size: number }) {
  const { n, d } = useMemo(() => qrPath(value), [value]);
  return <Svg width={size} height={size} viewBox={`0 0 ${n} ${n}`}><Path d={d} fill={C.navy} /></Svg>;
}

export const ShareCard = forwardRef<ComponentRef<typeof View>, ShareCardProps>(function ShareCard(p, ref) {
  const L = p.format === 'story' ? STORY : SQUARE;
  const k = p.width / L.w;
  const u = (n: number) => n * k;
  const pattern = useMemo(() => generatePattern(p.seed, L.w, L.h, L.photoCx, L.photoCy), [p.seed, L]);
  const serif: TextStyle = { fontFamily: CARD_FONTS.serif };
  const story = p.format === 'story';
  const grid = p.counts.slice(0, story ? 4 : 4);
  const photo = (
    <View style={{ position: 'absolute', left: u(L.photoCx - L.photo / 2), top: u(L.photoCy - L.photo / 2), width: u(L.photo), height: u(L.photo), borderRadius: u(L.photo / 2),
      borderWidth: u(8), borderColor: C.white, backgroundColor: C.photoFill, alignItems: 'center', justifyContent: 'center', overflow: 'hidden' }}>
      {p.profile.photoUri ? <Image source={{ uri: p.profile.photoUri }} style={{ width: '100%', height: '100%' }} accessibilityIgnoresInvertColors />
        : <Text style={[serif, { color: C.white, fontSize: u(L.photo * 0.36), fontWeight: '700' }]}>{initials(p.profile.name)}</Text>}
    </View>
  );
  const sub = [p.profile.roleLabel, p.profile.department ?? p.profile.specialty].filter(Boolean).join(' · ');
  return (
    <View ref={ref} collapsable={false} testID="achievement-card" accessible accessibilityRole="image"
      accessibilityLabel={`${p.profile.name}. ${p.periodLabel}. ${[p.hero, ...grid].filter(Boolean).map((c) => `${metricLabel(p.lang, c!.key)}: ${c!.count}`).join('. ')}`}
      style={{ width: u(L.w), height: u(L.h), backgroundColor: C.navy, overflow: 'hidden' }}>
      <Svg width={u(L.w)} height={u(L.h)} viewBox={`0 0 ${L.w} ${L.h}`} style={{ position: 'absolute', left: 0, top: 0 }}>
        <Rect width={L.w} height={L.h} fill={C.navy} />
        {pattern.strokes.map((s, i) => <Path key={i} d={s.d} fill="none" stroke={s.stroke} strokeWidth={s.width} strokeOpacity={s.opacity} strokeLinecap="round" strokeLinejoin="round" />)}
        {LAYERS.microText ? <><Defs><Path id="mt" d={pattern.microPath} /></Defs><SvgText fontSize={6.5} fill={C.mint} fillOpacity={0.55}><TextPath href="#mt">{pattern.microText}</TextPath></SvgText></> : null}
      </Svg>
      {/* header: mark + wordmark, period pill */}
      <View style={{ position: 'absolute', top: u(L.topY), left: u(L.side), right: u(L.side), flexDirection: 'row', alignItems: 'center' }}>
        <Image source={require('../../assets/brand/medicabria-mark.png')} style={{ width: u(64), height: u(50), marginRight: u(18), tintColor: C.white }} resizeMode="contain" accessibilityIgnoresInvertColors />
        <Text style={{ color: C.white, fontSize: u(44), fontWeight: '800' }}>Medicabria</Text>
        <Text style={{ marginLeft: 'auto', color: C.mint, fontSize: u(26), fontWeight: '600', borderWidth: u(2), borderColor: C.pillBorder, borderRadius: u(999), paddingVertical: u(10), paddingHorizontal: u(24) }}>{p.periodLabel}</Text>
      </View>
      {photo}
      {/* who */}
      <View style={story ? { position: 'absolute', top: u(700), left: u(L.side), right: u(L.side), alignItems: 'center' }
        : { position: 'absolute', top: u(L.photoCy - 110), left: u(L.photoCx + L.photo / 2 + 48), right: u(L.side) }}>
        <Text numberOfLines={2} style={[serif, { color: C.white, fontSize: u(story ? 76 : 62), fontWeight: '700', textAlign: story ? 'center' : 'left' }]}>{p.profile.name}</Text>
        {sub ? <Text numberOfLines={2} style={{ color: C.textSoft, fontSize: u(30), marginTop: u(8), textAlign: story ? 'center' : 'left' }}>{sub}</Text> : null}
        {p.profile.staffId ? <Text style={{ marginTop: u(16), alignSelf: story ? 'center' : 'flex-start', color: C.navy, backgroundColor: C.mint, fontSize: u(26), fontWeight: '700', letterSpacing: u(3), borderRadius: u(10), paddingVertical: u(6), paddingHorizontal: u(18), overflow: 'hidden' }}>{p.profile.staffId}</Text> : null}
        {p.organisationName ? <Text numberOfLines={1} style={{ color: C.mint, fontSize: u(26), marginTop: u(12), textAlign: story ? 'center' : 'left' }}>{p.organisationName}</Text> : null}
      </View>
      {/* hero number */}
      {story && p.hero ? (
        <View style={{ position: 'absolute', top: u(STORY.bigY), left: 0, right: 0, alignItems: 'center' }}>
          <Text style={{ color: C.mint, fontSize: u(26), fontWeight: '700', letterSpacing: u(5), textTransform: 'uppercase' }}>{p.heroLabel}</Text>
          <Text style={[serif, { color: C.white, fontSize: u(170), fontWeight: '700', lineHeight: u(190) }]}>{fmt(p.hero.count, p.lang)}<Text style={{ fontSize: u(40), fontWeight: '600' }}> {metricLabel(p.lang, p.hero.key).toLowerCase()}</Text></Text>
        </View>
      ) : null}
      {/* grid of counts */}
      <View style={{ position: 'absolute', top: u(story ? STORY.gridY : 520), left: u(L.side), right: u(L.side), flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between' }}>
        {(story ? grid : [p.hero, ...grid].filter((c): c is CardCount => !!c).slice(0, 4)).map((c) => (
          <View key={c.key} style={{ width: '48.5%', marginBottom: u(22), backgroundColor: C.navyPanel, borderWidth: u(2), borderColor: C.panelBorder, borderRadius: u(28), paddingVertical: u(story ? 22 : 16), paddingHorizontal: u(30) }}>
            <Text style={[serif, { color: C.white, fontSize: u(story ? 64 : 56), fontWeight: '700' }]}>{fmt(c.count, p.lang)}</Text>
            <Text numberOfLines={2} style={{ color: C.textSoft, fontSize: u(26) }}>{metricLabel(p.lang, c.key)}</Text>
          </View>
        ))}
      </View>
      {story ? <Text numberOfLines={4} style={{ position: 'absolute', top: u(STORY.msgY), left: u(L.side), right: u(L.side), color: C.textBody, fontSize: u(28), lineHeight: u(40) }}>{p.message}</Text> : null}
      {/* footer: QR + verify + credit */}
      <View style={{ position: 'absolute', bottom: u(story ? 100 : 50), left: u(L.side), right: u(L.side), flexDirection: 'row', alignItems: 'center' }}>
        <View style={{ backgroundColor: C.white, borderRadius: u(20), padding: u(14), marginRight: u(26) }}><QrSvg value={p.verificationUrl} size={u(story ? 150 : 130)} /></View>
        <View style={{ flex: 1 }}>
          <Text style={{ color: C.white, fontSize: u(28), fontWeight: '700', marginBottom: u(6) }}>{achText(p.lang, 'scanToVerify')}</Text>
          <Text numberOfLines={1} style={{ color: C.textFoot, fontSize: u(24) }}>{p.verificationUrl.replace('https://', '')}</Text>
          <Text style={{ color: C.textFoot, fontSize: u(24) }}>{achText(p.lang, 'developedBy')}</Text>
        </View>
      </View>
    </View>
  );
});

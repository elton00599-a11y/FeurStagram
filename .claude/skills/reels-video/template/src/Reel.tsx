import React from 'react';
import {
  AbsoluteFill,
  Audio,
  Img,
  Sequence,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';

// FeurStagram brand palette (design/guidelines/brand-guidelines.md)
const PALETTE = {
  dark: {bg: '#050505', fg: '#F7F7F7', surface: '#121212', line: '#303030', secondary: '#C7C7C7', muted: '#A3A3A3'},
  light: {bg: '#F7F7F7', fg: '#050505', surface: '#FFFFFF', line: '#D4D4D4', secondary: '#303030', muted: '#6B6B6B'},
};

export type Scene = {
  /** title: big headline; text: headline + body; image: picture with caption; logo: brand outro */
  type: 'title' | 'text' | 'image' | 'logo';
  title?: string;
  text?: string;
  /** file in public/ (e.g. "shot.png") or an https URL */
  image?: string;
  seconds?: number;
};

export type ReelProps = {
  theme?: 'dark' | 'light';
  format?: 'reel' | 'square' | 'landscape';
  fps?: number;
  /** show story-style progress bars at the top */
  progress?: boolean;
  /** file in public/ or URL */
  music?: string;
  scenes: Scene[];
};

export const defaultProps: ReelProps = {
  theme: 'dark',
  format: 'reel',
  progress: true,
  scenes: [
    {type: 'title', title: 'Instagram, without the noise.', seconds: 3},
    {type: 'text', title: 'No Reels. No feed.', text: 'Keep DMs, stories, search and profiles.', seconds: 3.5},
    {type: 'logo', text: 'Open source · Android', seconds: 3},
  ],
};

const sceneFrames = (s: Scene, fps: number) => Math.max(1, Math.round((s.seconds ?? 3) * fps));
export const totalFrames = (p: ReelProps, fps: number) =>
  p.scenes.reduce((sum, s) => sum + sceneFrames(s, fps), 0);

const src = (path: string) => (/^https?:\/\//.test(path) ? path : staticFile(path));

const fontFaces = `
@font-face { font-family: 'Inter'; src: url('${staticFile('InterVariable.woff2')}') format('woff2'); font-weight: 100 900; }
@font-face { font-family: 'Inter Black'; src: url('${staticFile('Inter-Black.otf')}') format('opentype'); font-weight: 900; }
`;

/** Fade + rise in at start, fade out at end of each scene. */
const useEnter = (delay = 0) => {
  const frame = useCurrentFrame();
  const {fps, durationInFrames} = useVideoConfig();
  const s = spring({frame: frame - delay, fps, config: {damping: 200}});
  const out = interpolate(frame, [durationInFrames - 8, durationInFrames], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  return {opacity: s * out, transform: `translateY(${(1 - s) * 60}px)`};
};

const SceneView: React.FC<{scene: Scene; c: typeof PALETTE.dark; dark: boolean; unit: number}> = ({
  scene,
  c,
  dark,
  unit,
}) => {
  const head = useEnter(0);
  const mid = useEnter(6);
  const body = useEnter(8);
  const late = useEnter(12);
  const frame = useCurrentFrame();
  const {durationInFrames} = useVideoConfig();
  const pad = unit * 0.08;

  const headline: React.CSSProperties = {
    fontFamily: 'Inter',
    fontWeight: 900,
    fontSize: unit * 0.1,
    lineHeight: 1.08,
    letterSpacing: '-0.02em',
    color: c.fg,
    margin: 0,
  };
  const para: React.CSSProperties = {
    fontFamily: 'Inter',
    fontWeight: 400,
    fontSize: unit * 0.045,
    lineHeight: 1.4,
    color: c.secondary,
    marginTop: unit * 0.04,
  };

  if (scene.type === 'logo') {
    const tone = dark ? undefined : 'invert(1)'; // paper artwork, inverted to ink on light
    return (
      <AbsoluteFill style={{alignItems: 'center', justifyContent: 'center', gap: unit * 0.05}}>
        <Img
          src={staticFile('symbol-paper.svg')}
          style={{width: unit * 0.28, ...head, filter: tone}}
        />
        <Img
          src={staticFile('wordmark-paper.svg')}
          style={{width: unit * 0.7, ...mid, filter: tone}}
        />
        {scene.text ? <div style={{...para, color: c.muted, ...late}}>{scene.text}</div> : null}
      </AbsoluteFill>
    );
  }

  if (scene.type === 'image' && scene.image) {
    const zoom = interpolate(frame, [0, durationInFrames], [1.0, 1.08]);
    return (
      <AbsoluteFill style={{padding: pad, justifyContent: 'center', gap: unit * 0.05}}>
        <div style={{borderRadius: unit * 0.04, overflow: 'hidden', border: `2px solid ${c.line}`, ...head}}>
          <Img src={src(scene.image)} style={{width: '100%', display: 'block', transform: `scale(${zoom})`}} />
        </div>
        {scene.title ? <h1 style={{...headline, fontSize: unit * 0.07, ...body}}>{scene.title}</h1> : null}
        {scene.text ? <div style={{...para, marginTop: 0, ...body}}>{scene.text}</div> : null}
      </AbsoluteFill>
    );
  }

  return (
    <AbsoluteFill style={{padding: pad, justifyContent: 'center'}}>
      <h1 style={{...headline, fontSize: scene.type === 'title' ? unit * 0.12 : unit * 0.09, ...head}}>
        {scene.title}
      </h1>
      {scene.text ? <div style={{...para, ...body}}>{scene.text}</div> : null}
    </AbsoluteFill>
  );
};

const Progress: React.FC<{props: ReelProps; c: typeof PALETTE.dark; unit: number}> = ({props, c, unit}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  let start = 0;
  return (
    <div style={{position: 'absolute', top: unit * 0.04, left: unit * 0.04, right: unit * 0.04, display: 'flex', gap: 8}}>
      {props.scenes.map((s, i) => {
        const len = sceneFrames(s, fps);
        const fill = interpolate(frame, [start, start + len], [0, 1], {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'});
        start += len;
        return (
          <div key={i} style={{flex: 1, height: 6, borderRadius: 3, background: c.line, overflow: 'hidden'}}>
            <div style={{width: `${fill * 100}%`, height: '100%', background: c.fg}} />
          </div>
        );
      })}
    </div>
  );
};

export const Reel: React.FC<ReelProps> = (props) => {
  const {fps, width, height} = useVideoConfig();
  const dark = (props.theme ?? 'dark') === 'dark';
  const c = dark ? PALETTE.dark : PALETTE.light;
  const unit = Math.min(width, height);
  let from = 0;
  return (
    <AbsoluteFill style={{background: c.bg}}>
      <style>{fontFaces}</style>
      {props.music ? <Audio src={src(props.music)} /> : null}
      {props.scenes.map((scene, i) => {
        const len = sceneFrames(scene, fps);
        const seq = (
          <Sequence key={i} from={from} durationInFrames={len}>
            <SceneView scene={scene} c={c} dark={dark} unit={unit} />
          </Sequence>
        );
        from += len;
        return seq;
      })}
      {props.progress !== false ? <Progress props={props} c={c} unit={unit} /> : null}
    </AbsoluteFill>
  );
};

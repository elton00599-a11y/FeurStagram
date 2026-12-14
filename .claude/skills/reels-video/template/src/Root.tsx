import React from 'react';
import {Composition} from 'remotion';
import {Reel, ReelProps, defaultProps, totalFrames} from './Reel';

export const Root: React.FC = () => (
  <Composition
    id="Reel"
    component={Reel}
    fps={30}
    width={1080}
    height={1920}
    durationInFrames={totalFrames(defaultProps, 30)}
    defaultProps={defaultProps}
    calculateMetadata={({props}) => {
      const p = props as ReelProps;
      const fps = p.fps ?? 30;
      const [width, height] =
        p.format === 'square' ? [1080, 1080] : p.format === 'landscape' ? [1920, 1080] : [1080, 1920];
      return {fps, width, height, durationInFrames: totalFrames(p, fps)};
    }}
  />
);

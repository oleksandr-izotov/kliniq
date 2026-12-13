/* Orthographic surface samples from the same Blender cameras as the product renders.
   Samples are packed as x:u16, y:u16, z:u8, light:u8, all normalized. */
type Paint = {
	draw: (t: number, phase: number, angle: number, scale: number) => void;
	dispose: () => void;
};
const vertex = `
attribute vec4 before, after;
uniform float time, morph, spin, pixel;
varying vec4 tint;
float hash(float n){return fract(sin(n)*43758.5453);}
void main(){
 float h=hash(before.x*486.1+after.y*128.9);
 float k=hash(before.y*157.3+after.z*194.3);
 float p=smoothstep(.03,.97,morph+(h-.5)*.24);
 float curve=sin(p*3.1415926);
 vec3 a=before.xyz-.5, b=after.xyz-.5;
 float m=cos(spin),n=sin(spin);
 a.xy=mat2(m,n,-n,m)*a.xy;
 b=b*.81;
 vec3 pt=mix(a,b,p);
 float r=curve*(.055+.26*pow(k,3.0));
 float wave=pt.x*7.7+time*1.35+h*2.7;
 pt+=vec3(cos(wave+h*9.),sin(wave)*.63+.52*cos(11.*k+time),sin(wave*2.1))*r;
 float turn=curve*(4.7+1.5*k)+sin(time*.8)*.16;
 pt.xz=mat2(cos(turn),sin(turn),-sin(turn),cos(turn))*pt.xz;
 float roll=curve*(.35+.55*h);
 pt.xy=mat2(cos(roll),sin(roll),-sin(roll),cos(roll))*pt.xy;
 float depth=pt.z*.48+1.;
 pt.xy*=depth;
 float shade=mix(before.w,after.w,p);
 float flash=pow(max(0.,cos(pt.y*9.+time*3.2)),15.);
 vec3 col=mix(vec3(.045,.40,.42),vec3(.79,1.,.93),shade*shade);
 tint=vec4(col+vec3(.23,.38,.31)*flash, (.39+.52*h)*shade*depth);
 gl_Position=vec4(pt.xy*1.49,0.,1.);
 gl_PointSize=clamp(pixel*(.62+1.35*h+flash*.52)*depth,1.,5.);
}`;
const fragment = `
precision mediump float;
varying vec4 tint;
void main(){
 float w=1.-smoothstep(.15,.5,length(gl_PointCoord-.5));
 gl_FragColor=vec4(tint.rgb,tint.a*w);
}`;
function gpu(canvas: HTMLCanvasElement, data: Float32Array): Paint | null {
	const gl = canvas.getContext('webgl', {
		alpha: true,
		antialias: false,
		depth: false,
		powerPreference: 'low-power'
	});
	if (!gl) return null;
	const program = gl.createProgram()!;
	for (const [type, src] of [
		[gl.VERTEX_SHADER, vertex],
		[gl.FRAGMENT_SHADER, fragment]
	] as const) {
		const shader = gl.createShader(type)!;
		gl.shaderSource(shader, src);
		gl.compileShader(shader);
		gl.attachShader(program, shader);
		gl.deleteShader(shader);
	}
	gl.linkProgram(program);
	if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
		gl.deleteProgram(program);
		return null;
	}
	gl.useProgram(program);
	const buf = gl.createBuffer();
	gl.bindBuffer(gl.ARRAY_BUFFER, buf);
	gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW);
	for (const [i, name] of ['before', 'after'].entries()) {
		const index = gl.getAttribLocation(program, name);
		gl.enableVertexAttribArray(index);
		gl.vertexAttribPointer(index, 4, gl.FLOAT, false, 32, i * 16);
	}
	gl.enable(gl.BLEND);
	gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE, gl.ONE, gl.ONE);
	const u = ['time', 'morph', 'spin', 'pixel'].map((n) => gl.getUniformLocation(program, n));
	return {
		draw(time, phase, angle, scale) {
			gl.viewport(0, 0, canvas.width, canvas.height);
			gl.clear(gl.COLOR_BUFFER_BIT);
			[time, phase, -angle, scale].forEach((value, i) => gl.uniform1f(u[i], value));
			gl.drawArrays(gl.POINTS, 0, data.length / 8);
		},
		dispose() {
			gl.deleteBuffer(buf);
			gl.deleteProgram(program);
		}
	};
}
// Small software fallback for browsers that disable WebGL. Only active during the reveal.
function software(canvas: HTMLCanvasElement, d: Float32Array): Paint | null {
	const ctx = canvas.getContext('2d');
	if (!ctx) return null;
	return {
		draw(t, p, a, scale) {
			const w = canvas.width,
				arc = Math.sin(Math.PI * p),
				co = Math.cos(a),
				si = Math.sin(a);
			ctx.clearRect(0, 0, w, w);
			ctx.fillStyle = '#9bffed';
			const stride = w < 660 ? 48 : 32;
			for (let i = 0; i < d.length; i += stride) {
				const h = d[i + 5],
					x0 = d[i] - 0.5,
					y0 = d[i + 1] - 0.5;
				let x = (x0 * co + y0 * si) * (1 - p) + (d[i + 4] - 0.5) * 0.81 * p;
				let y = (y0 * co - x0 * si) * (1 - p) + (h - 0.5) * 0.81 * p;
				const z = (1 - p) * d[i + 2] + p * d[i + 6] - 0.5;
				const k = arc * (0.03 + 0.12 * h);
				x += k * Math.cos(i + t * 0.68) + z * 0.43 * Math.sin(arc * 4.3 + t * 0.24);
				y += k * Math.sin(x * 11 + t + 0.7 * i);
				const r = scale * (1.2 + d[i + 1]);
				ctx.globalAlpha = Math.min(1, 0.24 + d[i + 3] * 0.71);
				ctx.fillRect((0.5 + 0.745 * x) * w, (0.5 - 0.745 * y) * w, r, r);
			}
		},
		dispose() {
			ctx.clearRect(0, 0, canvas.width, canvas.height);
		}
	};
}
export async function clouds(canvas: HTMLCanvasElement, signal: AbortSignal) {
	const pair = await Promise.all(
		['lamp', 'theatre'].map(async (name) => {
			const response = await fetch('/kliniq/' + name + '.bin', { signal });
			if (!response.ok) throw Error('Missing theatre asset');
			return new DataView(await response.arrayBuffer());
		})
	);
	const count = pair[0].byteLength / 6;
	if (!Number.isInteger(count) || count <= 0 || count > 90000 || count * 6 !== pair[1].byteLength)
		return null;
	const data = new Float32Array(count * 8);
	for (let i = 0; i < count; i++) {
		for (let n = 0; n < 2; n++) {
			const start = i * 8 + n * 4,
				off = i * 6,
				v = pair[n];
			data[start] = v.getUint16(off, true) / 65535;
			data[start + 1] = v.getUint16(off + 2, true) / 65535;
			data[start + 2] = v.getUint8(off + 4) / 255;
			data[start + 3] = v.getUint8(off + 5) / 255;
		}
	}
	if (signal.aborted) return null;
	return gpu(canvas, data) ?? software(canvas, data);
}

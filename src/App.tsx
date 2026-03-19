/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useState, useEffect, useRef } from 'react';
import { 
  TerminalSquare,
  Shield, 
  Globe, 
  Zap, 
  Box,
  Key,
  Network,
  Cpu,
  Activity,
  Monitor,
  Edit3,
  Clock,
  HardDrive
} from 'lucide-react';
import { GoogleGenAI } from "@google/genai";

// Extracted configuration constants
const SIMULATION_DELAYS = {
  BROADCAST: 800,
  EXECUTE: 1200,
  TRANSITION: 1000,
  AUTH: 600,
  PATCH: 1000
};

const INITIAL_HISTORY = [
  { type: 'sys', content: 'NEWMAN S // RSI V3 INDUSTRIAL AUTOMATA' },
  { type: 'sys', content: 'idx-admin session initialized. Linux kernel v6.5.0-1014-gcp active.' },
  { type: 'sys', content: 'Type "help" to see available commands or "ls" to browse the filesystem.' }
];

// ✨ LLM Integration using @google/genai SDK
const callGemini = async (prompt: string, systemInstruction: string = "") => {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    throw new Error("GEMINI_API_KEY is not configured in environment variables.");
  }

  const ai = new GoogleGenAI({ apiKey });
  
  try {
    const response = await ai.models.generateContent({
      model: "gemini-2.5-flash-preview",
      contents: prompt,
      config: {
        systemInstruction: systemInstruction,
      },
    });
    return response.text || "NO_RESPONSE";
  } catch (error) {
    console.error("Gemini API Error:", error);
    throw error;
  }
};

// RSI Swan Logo Watermark Component
const RSIBranding = () => (
  <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none opacity-[0.04] select-none mix-blend-screen z-0">
    <svg width="400" height="400" viewBox="0 0 200 200" className="fill-current text-blue-200">
      {/* Abstracted Swan/RSI Geometry based on the uploaded reference */}
      <path d="M 60 140 C 40 140, 30 110, 35 90 C 40 70, 55 50, 75 50 L 140 50 L 170 80 L 140 110 L 90 110 L 110 130 L 160 130 L 180 150 L 70 150 C 65 150, 60 145, 60 140 Z" />
      <path d="M 65 95 C 55 95, 50 110, 55 120 C 60 130, 70 135, 80 135 L 100 135 L 80 115 L 65 115 Z" />
      <polygon points="110,60 130,60 150,80 130,100 110,100 130,80" />
    </svg>
    <div className="text-3xl font-black tracking-[0.5em] mt-8 text-blue-200 uppercase">
      RSI V3
    </div>
    <div className="text-sm font-bold tracking-[0.8em] mt-2 text-blue-200/80 uppercase">
      Industrial Automata
    </div>
  </div>
);

interface HistoryItem {
  id: string;
  type: 'sys' | 'cmd' | 'out' | 'html';
  content: string;
  path?: string;
}

interface VfsNode {
  type: 'dir' | 'file';
  children?: string[];
  content?: string;
}

export default function App() {
  const [history, setHistory] = useState<HistoryItem[]>(() => 
    INITIAL_HISTORY.map(item => ({ ...item, id: crypto.randomUUID() })) as HistoryItem[]
  );
  const [input, setInput] = useState('');
  const [isProcessing, setIsProcessing] = useState(false);
  const [startTime] = useState(Date.now());
  const [theme, setTheme] = useState<'emerald' | 'amber' | 'cyan' | 'rose'>('emerald');
  const [editingFile, setEditingFile] = useState<{ path: string, content: string } | null>(null);
  
  // Workspace State
  const [vaultStatus, setVaultStatus] = useState('UNSEALED');
  const [replicas, setReplicas] = useState(4);
  const [cwd, setCwd] = useState('/home/idx-admin');
  
  // Command buffer state for Up/Down arrow navigation
  const [commandBuffer, setCommandBuffer] = useState<string[]>([]);
  const [bufferIndex, setBufferIndex] = useState(-1);
  
  const scrollRef = useRef<HTMLDivElement>(null);

  // Virtual File System (VFS)
  const vfs = useRef<Record<string, VfsNode>>({
    '/': { type: 'dir', children: ['home', 'etc', 'var'] },
    '/home': { type: 'dir', children: ['idx-admin'] },
    '/home/idx-admin': { type: 'dir', children: ['readme.txt', 'config.json', '.env', 'scripts'] },
    '/home/idx-admin/readme.txt': { type: 'file', content: 'NEWMAN S KERNEL\nRSI V3 Industrial Automata\n\nWelcome to your decentralized workspace. Proceed with caution.' },
    '/home/idx-admin/config.json': { type: 'file', content: '{\n  "orchestrator": "kubernetes",\n  "mesh": "matrix-e2ee",\n  "llm_backend": "gemini-1.5-flash"\n}' },
    '/home/idx-admin/.env': { type: 'file', content: 'IDX_PROJECT_ID=newman-s-prod\nVAULT_SEAL_KEY=********\nENVIRONMENT=production' },
    '/home/idx-admin/scripts': { type: 'dir', children: ['deploy.sh'] },
    '/home/idx-admin/scripts/deploy.sh': { type: 'file', content: '#!/bin/bash\necho "Scaling swarm..."\nidx swarm scale 8' },
    '/etc': { type: 'dir', children: ['resolv.conf', 'hosts'] },
    '/etc/resolv.conf': { type: 'file', content: 'nameserver 8.8.8.8\nnameserver 8.8.4.4' },
    '/etc/hosts': { type: 'file', content: '127.0.0.1 localhost\n10.0.0.1 newman-control-plane' },
    '/var': { type: 'dir', children: ['log'] },
    '/var/log': { type: 'dir', children: ['syslog'] },
    '/var/log/syslog': { type: 'file', content: 'May 14 08:32:01 newman-s kernel: [ 0.000000] Linux version 6.5.0\nMay 14 08:32:02 newman-s vault: Enclave initialized.' }
  });

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [history]);

  const addLine = (type: HistoryItem['type'], content: string, pathOverride: string | null = null) => {
    setHistory(prev => [...prev, { 
      id: crypto.randomUUID(), 
      type, 
      content, 
      path: pathOverride || cwd 
    }]);
  };

  const resolvePath = (targetPath: string | undefined) => {
    if (!targetPath) return cwd;
    if (targetPath === '/') return '/';
    
    let path = targetPath;
    // Handle ~ (home dir)
    if (path.startsWith('~')) {
      path = '/home/idx-admin' + path.substring(1);
    }
    
    const baseParts = path.startsWith('/') ? [] : cwd === '/' ? [] : cwd.split('/').filter(Boolean);
    const targetParts = path.split('/').filter(Boolean);
    
    for (const part of targetParts) {
      if (part === '..') baseParts.pop();
      else if (part !== '.') baseParts.push(part);
    }
    
    const resolved = '/' + baseParts.join('/');
    return resolved === '' ? '/' : resolved;
  };

  const getVfsNode = (path: string) => {
    if (path === '/') return vfs.current['/'];
    return vfs.current[path];
  };

  const executeCommand = async (cmd: string): Promise<string | { html: string } | null> => {
    const args = cmd.trim().split(/\s+/);
    const action = args[0].toLowerCase();

    switch (action) {
      // --- LINUX FILE SYSTEM COMMANDS ---
      case 'ls': {
        const targetDir = resolvePath(args[1]);
        const node = getVfsNode(targetDir);
        if (!node) return `ls: cannot access '${args[1] || '.'}': No such file or directory`;
        if (node.type === 'file') return targetDir.split('/').pop() || '';
        
        let out = '';
        node.children?.forEach(child => {
          const childPath = targetDir === '/' ? `/${child}` : `${targetDir}/${child}`;
          const isDir = vfs.current[childPath]?.type === 'dir';
          out += `<span class="${isDir ? 'text-blue-400 font-bold' : 'text-slate-300'}">${child}</span>  `;
        });
        return { html: out };
      }

      case 'cd': {
        const targetDir = resolvePath(args[1] || '~');
        const node = getVfsNode(targetDir);
        if (!node) return `cd: ${args[1]}: No such file or directory`;
        if (node.type !== 'dir') return `cd: ${args[1]}: Not a directory`;
        setCwd(targetDir);
        return null;
      }

      case 'pwd':
        return cwd;

      case 'cat': {
        if (!args[1]) return "cat: missing operand";
        const targetFile = resolvePath(args[1]);
        const node = getVfsNode(targetFile);
        if (!node) return `cat: ${args[1]}: No such file or directory`;
        if (node.type === 'dir') return `cat: ${args[1]}: Is a directory`;
        return node.content || "";
      }

      case 'mkdir': {
        if (!args[1]) return "mkdir: missing operand";
        const targetDir = resolvePath(args[1]);
        if (getVfsNode(targetDir)) return `mkdir: cannot create directory '${args[1]}': File exists`;
        
        const parentDir = targetDir.substring(0, targetDir.lastIndexOf('/')) || '/';
        const newFolderName = targetDir.split('/').pop();
        const parentNode = getVfsNode(parentDir);
        
        if (!parentNode || parentNode.type !== 'dir' || !newFolderName) return `mkdir: cannot create directory '${args[1]}': No such file or directory`;
        
        // Mutate VFS
        vfs.current[targetDir] = { type: 'dir', children: [] };
        parentNode.children?.push(newFolderName);
        return null;
      }

      case 'whoami':
        return "idx-admin";

      case 'env':
        return `SHELL=/bin/bash\nUSER=idx-admin\nPWD=${cwd}\nHOME=/home/idx-admin\nTERM=xterm-256color\nVAULT_STATUS=${vaultStatus}`;

      case 'ping': {
        if (!args[1]) return "ping: usage error: Destination address required";
        setIsProcessing(true);
        addLine('out', `PING ${args[1]} (10.128.0.5) 56(84) bytes of data.`);
        for(let i=1; i<=3; i++) {
          await new Promise(r => setTimeout(r, 800));
          addLine('out', `64 bytes from ${args[1]} (10.128.0.5): icmp_seq=${i} ttl=117 time=${(Math.random()*15+5).toFixed(1)} ms`);
        }
        return `--- ${args[1]} ping statistics ---\n3 packets transmitted, 3 received, 0% packet loss`;
      }

      case 'clear':
        setHistory([]);
        return null;

      case 'uptime': {
        const diff = Math.floor((Date.now() - startTime) / 1000);
        const h = Math.floor(diff / 3600);
        const m = Math.floor((diff % 3600) / 60);
        const s = diff % 60;
        return `up ${h}h ${m}m ${s}s, 1 user, load average: 0.04, 0.05, 0.01`;
      }

      case 'uname':
        if (args[1] === '-a') return `Linux newman-s 6.5.0-1014-gcp #14-Ubuntu SMP PREEMPT_DYNAMIC Thu Mar 19 04:05:59 UTC 2026 x86_64 x86_64 x86_64 GNU/Linux`;
        return `Linux`;

      case 'df':
        return `Filesystem     1K-blocks      Used Available Use% Mounted on\n/dev/sda1       51475068  12451240  36383828  26% /\ntmpfs            1638400         0   1638400   0% /dev/shm\n/dev/sdb1      102625280    610304  96772096   1% /home`;

      case 'netstat':
        return `Active Internet connections (w/o servers)\nProto Recv-Q Send-Q Local Address           Foreign Address         State      \ntcp        0      0 10.128.0.5:443          172.217.16.142:54322    ESTABLISHED\ntcp        0      0 10.128.0.5:22           192.168.1.50:61234      ESTABLISHED\ntcp        0      0 10.128.0.5:8080         0.0.0.0:*               LISTEN     `;

      case 'top': {
        const procs = [
          { pid: 1, user: 'root', pr: 20, ni: 0, virt: '165M', res: '12M', shr: '8M', s: 'S', cpu: 0.0, mem: 0.1, time: '0:01.24', command: 'systemd' },
          { pid: 42, user: 'idx-ad', pr: 20, ni: 0, virt: '2.4G', res: '156M', shr: '42M', s: 'R', cpu: 1.2, mem: 1.4, time: '0:15.62', command: 'gemini-core' },
          { pid: 104, user: 'idx-ad', pr: 20, ni: 0, virt: '850M', res: '64M', shr: '24M', s: 'S', cpu: 0.3, mem: 0.6, time: '0:04.11', command: 'vault-enclave' },
          { pid: 215, user: 'root', pr: 20, ni: 0, virt: '120M', res: '4M', shr: '2M', s: 'S', cpu: 0.0, mem: 0.0, time: '0:00.05', command: 'sshd' },
        ];
        let out = `<span class="bg-slate-700 px-1 text-slate-100">  PID USER      PR  NI    VIRT    RES    SHR S  %CPU  %MEM     TIME+ COMMAND  </span>\n`;
        procs.forEach(p => {
          out += `${p.pid.toString().padStart(5)} ${p.user.padEnd(8)} ${p.pr.toString().padStart(3)} ${p.ni.toString().padStart(3)} ${p.virt.padStart(7)} ${p.res.padStart(6)} ${p.shr.padStart(6)} ${p.s}  ${p.cpu.toFixed(1).padStart(4)}  ${p.mem.toFixed(1).padStart(4)}   ${p.time.padStart(7)} ${p.command}\n`;
        });
        return { html: out };
      }

      case 'theme': {
        const t = args[1]?.toLowerCase();
        if (['emerald', 'amber', 'cyan', 'rose'].includes(t)) {
          setTheme(t as any);
          return `Theme switched to ${t}.`;
        }
        return `Usage: theme [emerald|amber|cyan|rose]`;
      }

      case 'nano': {
        if (!args[1]) return "nano: missing file operand";
        const targetFile = resolvePath(args[1]);
        const node = getVfsNode(targetFile);
        if (node && node.type === 'dir') return `nano: ${args[1]}: Is a directory`;
        
        setEditingFile({
          path: targetFile,
          content: node?.content || ""
        });
        return null;
      }

      // --- IDX / NEWMAN S CUSTOM COMMANDS ---
      case 'help':
        return `NEWMAN S // WORKSPACE CAPABILITIES
--------------------------------------------------
FILE SYSTEM:
  ls, cd, pwd, cat, mkdir, env, whoami, ping, clear
  nano [file]          - Edit text files
  df, uptime, uname    - System information

ORCHESTRATION & MESH:
  idx run "[prompt]"   - Execute cognitive task via Gemini API
  idx analyze          - Audit terminal session history using LLM
  idx swarm scale [n]  - Scale orchestrator deployment
  top, netstat         - Monitor system resources and network

SECURITY & KMS:
  vault status         - Check Cryptographic Enclave integrity
  vault seal / unseal  - Manage Matrix E2EE key access
  theme [color]        - Change terminal accent color`;

      case 'vault':
        if (args[1] === 'status') return `CRYPTOGRAPHIC ENCLAVE: ${vaultStatus}\nBackend: HashiCorp Vault\nKeys: Matrix E2EE, K8s SA Token`;
        if (args[1] === 'seal') { setVaultStatus('SEALED'); return `[SECURITY ALERT]: Vault sealed.`; }
        if (args[1] === 'unseal') { setVaultStatus('UNSEALED'); return `✔ Vault unsealed. Operations restored.`; }
        return `vault: unknown subcommand ${args[1]}`;

      case 'idx':
        if (args[1] === 'run') {
          if (vaultStatus === 'SEALED') return "ERROR: Cryptographic Enclave is SEALED. Vault must be unsealed.";
          const payload = args.slice(2).join(' ');
          if (!payload) return "Error: Missing task payload.";
          
          setIsProcessing(true);
          addLine('sys', `Establishing secure neural link to Gemini API...`);
          try {
            const response = await callGemini(
              payload, 
              "You are NEWMAN S, a Linux workspace assistant. Respond concisely and technically to the user's prompt."
            );
            return `[✨ GEMINI CORE]:\n${response}`;
          } catch(e: any) {
            return `[CRITICAL ERROR]: Neural link severed. ${e.message}`;
          }
        }
        if (args[1] === 'analyze') {
          if (vaultStatus === 'SEALED') return "ERROR: Enclave SEALED.";
          setIsProcessing(true);
          addLine('sys', `Compiling telemetry for ✨ LLM analysis...`);
          const historyText = history.map(h => `${h.type}: ${h.content}`).join('\n');
          try {
            const response = await callGemini(
              `Terminal history:\n${historyText}\n\nProvide a Linux sysadmin style security audit.`,
              "You are a strict Linux system auditor. Keep it under 3 sentences."
            );
            return `[✨ AUDIT REPORT]:\n${response}`;
          } catch(e: any) {
            return `[CRITICAL ERROR]: Audit failed. ${e.message}`;
          }
        }
        if (args[1] === 'swarm' && args[2] === 'scale') {
          const num = parseInt(args[3]);
          if (isNaN(num)) return "Usage: idx swarm scale <number>";
          setIsProcessing(true);
          addLine('sys', `Authenticating with K8s API...`);
          await new Promise(r => setTimeout(r, SIMULATION_DELAYS.AUTH));
          setReplicas(num);
          return `✔ Swarm scaled. Provisioning ${num} pods.`;
        }
        return `idx: unknown command ${args[1]}`;

      default:
        return `bash: ${action}: command not found`;
    }
  };

  const handleCommand = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!input.trim() || isProcessing) return;
    const cmd = input.trim();
    
    setCommandBuffer(prev => [...prev, cmd]);
    setBufferIndex(-1);
    
    addLine('cmd', cmd);
    setInput('');
    setIsProcessing(true);
    
    const output = await executeCommand(cmd);
    
    if (output) {
      if (typeof output === 'string') {
        addLine('out', output);
      } else if ('html' in output) {
        // Special case for ls HTML output
        setHistory(prev => [...prev, { id: crypto.randomUUID(), type: 'html', content: output.html }]);
      }
    }
    
    setIsProcessing(false);
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      if (bufferIndex < commandBuffer.length - 1) {
        const newIndex = bufferIndex + 1;
        setBufferIndex(newIndex);
        setInput(commandBuffer[commandBuffer.length - 1 - newIndex]);
      }
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      if (bufferIndex > 0) {
        const newIndex = bufferIndex - 1;
        setBufferIndex(newIndex);
        setInput(commandBuffer[commandBuffer.length - 1 - newIndex]);
      } else if (bufferIndex === 0) {
        setBufferIndex(-1);
        setInput('');
      }
    }
  };

  // Format CWD for prompt display
  const displayCwd = cwd.startsWith('/home/idx-admin') 
    ? cwd.replace('/home/idx-admin', '~') 
    : cwd;

  const themeColors = {
    emerald: 'text-emerald-400',
    amber: 'text-amber-500',
    cyan: 'text-cyan-400',
    rose: 'text-rose-400'
  };

  const themeBorders = {
    emerald: 'border-emerald-500/20',
    amber: 'border-amber-500/20',
    cyan: 'border-cyan-500/20',
    rose: 'border-rose-500/20'
  };

  const themeBg = {
    emerald: 'bg-emerald-500',
    amber: 'bg-amber-500',
    cyan: 'bg-cyan-500',
    rose: 'bg-rose-500'
  };

  const handleSaveNano = () => {
    if (!editingFile) return;
    const path = editingFile.path;
    const content = editingFile.content;
    
    const node = getVfsNode(path);
    if (node) {
      node.content = content;
    } else {
      // Create new file
      const parentDir = path.substring(0, path.lastIndexOf('/')) || '/';
      const fileName = path.split('/').pop();
      const parentNode = getVfsNode(parentDir);
      if (parentNode && parentNode.type === 'dir' && fileName) {
        vfs.current[path] = { type: 'file', content };
        parentNode.children?.push(fileName);
      }
    }
    setEditingFile(null);
    addLine('sys', `File saved: ${path}`);
  };

  return (
    <div className="h-screen w-full bg-[#131822] text-[#e2e8f0] font-mono flex flex-col overflow-hidden selection:bg-blue-900/50 relative">
      
      {/* Nano Editor Overlay */}
      {editingFile && (
        <div className="absolute inset-0 z-50 bg-[#131822] flex flex-col animate-in slide-in-from-bottom duration-300">
          <div className={`bg-[#1A212E] px-4 py-2 border-b border-[#2D3748] flex items-center justify-between`}>
            <div className="flex items-center gap-2">
              <Edit3 size={14} className={themeColors[theme]} />
              <span className="text-xs font-bold tracking-widest uppercase">NANO 2.9.3 - {editingFile.path}</span>
            </div>
            <div className="flex items-center gap-4 text-[10px] text-slate-400">
              <span>^O Save</span>
              <span>^X Exit</span>
            </div>
          </div>
          <textarea
            autoFocus
            className="flex-1 bg-transparent p-6 outline-none resize-none text-slate-300 text-sm leading-relaxed"
            value={editingFile.content}
            onChange={(e) => setEditingFile({ ...editingFile, content: e.target.value })}
            onKeyDown={(e) => {
              if (e.ctrlKey && e.key === 'o') {
                e.preventDefault();
                handleSaveNano();
              }
              if (e.ctrlKey && e.key === 'x') {
                e.preventDefault();
                setEditingFile(null);
              }
            }}
          />
          <div className="bg-[#1A212E] px-4 py-1 text-[10px] text-slate-500 border-t border-[#2D3748] flex justify-between">
            <span>[ Editing: {editingFile.path} ]</span>
            <span>UTF-8</span>
          </div>
        </div>
      )}

      {/* Background Watermark Branding */}
      <RSIBranding />

      {/* Terminal Header */}
      <div className="bg-[#1A212E]/95 backdrop-blur-md px-6 py-2.5 border-b border-[#2D3748] flex items-center justify-between z-10 shadow-md">
        <div className="flex items-center gap-5">
          <div className="flex gap-2 hover:opacity-80 transition-opacity">
            <div className="w-3 h-3 rounded-full bg-[#ff5f56]" />
            <div className="w-3 h-3 rounded-full bg-[#ffbd2e]" />
            <div className="w-3 h-3 rounded-full bg-[#27c93f]" />
          </div>
          <div className="h-4 w-px bg-slate-600" />
          <div className="flex items-center gap-2">
            <TerminalSquare size={15} className="text-blue-400" />
            <span className="text-[11px] font-bold text-slate-300 tracking-widest uppercase">
              RSI V3 <span className="text-slate-500">//</span> WORKSPACE
            </span>
          </div>
        </div>
        
        <div className="flex items-center gap-5">
          <div className="flex items-center gap-2 text-[10px] font-bold text-amber-500 tracking-widest">
            <Network size={12} /> ETH0: UP
          </div>
          <div className={`flex items-center gap-2 text-[10px] font-bold tracking-widest transition-colors ${vaultStatus === 'UNSEALED' ? themeColors[theme] : 'text-red-500'}`}>
            <Key size={12} className={vaultStatus === 'SEALED' ? 'animate-pulse' : ''} />
            VAULT: {vaultStatus}
          </div>
        </div>
      </div>

      {/* Output Console */}
      <div 
        ref={scrollRef}
        className="flex-1 overflow-y-auto p-6 space-y-2 text-[13px] z-10 scroll-smooth [&::-webkit-scrollbar]:w-2 [&::-webkit-scrollbar-thumb]:bg-slate-700/50 [&::-webkit-scrollbar-thumb]:rounded-full hover:[&::-webkit-scrollbar-thumb]:bg-slate-600 transition-all"
        aria-live="polite"
      >
        {history.map((line) => (
          <div key={line.id} className="animate-in fade-in duration-200">
            {line.type === 'sys' && (
              <div className="text-slate-400/80 mb-2">
                {line.content}
              </div>
            )}
            {line.type === 'cmd' && (
              <div className="flex gap-2 mt-1">
                <span className={`${themeColors[theme]} font-bold`}>idx-admin@newman-s</span>
                <span className="text-slate-400">:</span>
                <span className="text-blue-400 font-bold">{line.path?.startsWith('/home/idx-admin') ? line.path.replace('/home/idx-admin', '~') : line.path}</span>
                <span className="text-slate-400">$</span>
                <span className="text-slate-100 ml-1">{line.content}</span>
              </div>
            )}
            {line.type === 'out' && (
              <div className="text-slate-300 whitespace-pre-wrap ml-2 my-1 leading-relaxed">
                {line.content}
              </div>
            )}
            {line.type === 'html' && (
              <div 
                className="ml-2 my-1 leading-relaxed flex gap-4"
                dangerouslySetInnerHTML={{ __html: line.content }} 
              />
            )}
          </div>
        ))}
        {isProcessing && (
          <div className="flex gap-2 mt-1">
            <span className={`${themeColors[theme]} font-bold`}>idx-admin@newman-s</span>
            <span className="text-slate-400">:</span>
            <span className="text-blue-400 font-bold">{displayCwd}</span>
            <span className="text-slate-400">$</span>
            <div className="w-2 h-4 bg-slate-400 animate-pulse ml-2 mt-0.5" />
          </div>
        )}
      </div>

      {/* Input Bar */}
      <form onSubmit={handleCommand} className="px-6 py-4 bg-[#1A212E] border-t border-[#2D3748] flex items-center gap-3 z-10 shadow-[0_-5px_20px_rgba(0,0,0,0.2)] relative">
        <span className={`${themeColors[theme]} font-bold text-[13px]`}>idx-admin@newman-s</span>
        <span className="text-slate-400 text-[13px]">:</span>
        <span className="text-blue-400 font-bold text-[13px]">{displayCwd}</span>
        <span className="text-slate-400 text-[13px]">$</span>
        
        <input
          type="text"
          value={input}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={handleKeyDown}
          disabled={isProcessing}
          aria-label="Command line input"
          className="flex-1 bg-transparent border-none outline-none text-slate-100 font-mono text-[13px] caret-slate-400"
          autoFocus
        />
        <div className="absolute right-6 flex items-center gap-2 pointer-events-none">
           <div className={`w-2 h-2 rounded-full ${themeBg[theme]} opacity-70`} aria-hidden="true" />
        </div>
      </form>
    </div>
  );
}

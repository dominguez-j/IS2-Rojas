import {useCallback, useEffect, useRef, useState} from 'react';

import {
  DEFAULT_INVITATION_OPTIONS,
  type InvitationOptions,
} from '../model/ServerInvitation';
import {
  InvitationNotAllowedError,
  InvitationServerNotFoundError,
  type ServerInvitationRepository,
} from '../model/ServerInvitationRepository';

const COPIED_FEEDBACK_MS = 2000;

type InviteServerViewModelInput = {
  serverId: string;
  repository: ServerInvitationRepository;
  buildLink: (token: string) => string;
  copyToClipboard: (text: string) => Promise<void>;
};

function errorMessage(error: unknown): string {
  if (error instanceof InvitationNotAllowedError) {
    return 'Solo los miembros del servidor pueden invitar a otras personas.';
  }
  if (error instanceof InvitationServerNotFoundError) {
    return 'El servidor ya no existe.';
  }
  return 'No se pudo generar el enlace de invitación. Intentá nuevamente.';
}

/**
 * Flujo de creación del enlace: cada "Generar" crea una invitación nueva en el
 * backend, así que cambiar las opciones no regenera solo. Genera una con las
 * opciones por defecto al montar, que es el comportamiento del modal de
 * invitar (único consumidor de este hook).
 */
export function useInviteServerViewModel({
  serverId,
  repository,
  buildLink,
  copyToClipboard,
}: InviteServerViewModelInput) {
  const [options, setOptions] = useState<InvitationOptions>(
    DEFAULT_INVITATION_OPTIONS,
  );
  const [generatedWith, setGeneratedWith] = useState<InvitationOptions | null>(
    null,
  );
  const [link, setLink] = useState<string | null>(null);
  const [isGenerating, setIsGenerating] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const mountedRef = useRef(true);
  const copiedTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      if (copiedTimerRef.current) {
        clearTimeout(copiedTimerRef.current);
      }
    };
  }, []);

  const generate = useCallback(
    async (requested: InvitationOptions): Promise<void> => {
      setIsGenerating(true);
      setError(null);
      setCopied(false);
      try {
        const invitation = await repository.createInvitation(
          serverId,
          requested,
        );
        if (!mountedRef.current) {
          return;
        }
        setLink(buildLink(invitation.token));
        setGeneratedWith(requested);
      } catch (caught) {
        if (mountedRef.current) {
          setError(errorMessage(caught));
        }
      } finally {
        if (mountedRef.current) {
          setIsGenerating(false);
        }
      }
    },
    [buildLink, repository, serverId],
  );

  // Una sola vez aunque StrictMode monte el efecto dos veces: cada llamada
  // crea una invitación distinta en el backend.
  const initialRequestedRef = useRef(false);
  useEffect(() => {
    if (initialRequestedRef.current) {
      return;
    }
    initialRequestedRef.current = true;
    void generate(DEFAULT_INVITATION_OPTIONS);
  }, [generate]);

  const copyLink = useCallback(async () => {
    if (!link) {
      return;
    }
    try {
      await copyToClipboard(link);
    } catch {
      setError('No se pudo copiar el enlace. Copialo manualmente.');
      return;
    }
    setCopied(true);
    if (copiedTimerRef.current) {
      clearTimeout(copiedTimerRef.current);
    }
    copiedTimerRef.current = setTimeout(() => {
      if (mountedRef.current) {
        setCopied(false);
      }
    }, COPIED_FEEDBACK_MS);
  }, [copyToClipboard, link]);

  const optionsChanged =
    generatedWith !== null &&
    (generatedWith.maxAgeSeconds !== options.maxAgeSeconds ||
      generatedWith.maxUses !== options.maxUses);

  return {
    options,
    generatedWith,
    link,
    isGenerating,
    error,
    copied,
    optionsChanged,
    setMaxAgeSeconds: (maxAgeSeconds: number) =>
      setOptions(current => ({...current, maxAgeSeconds})),
    setMaxUses: (maxUses: number) =>
      setOptions(current => ({...current, maxUses})),
    regenerate: () => generate(options),
    copyLink,
  };
}
